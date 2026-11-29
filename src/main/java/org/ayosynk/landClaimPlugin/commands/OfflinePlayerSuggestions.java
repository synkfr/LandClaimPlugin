package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.models.ClaimPlayer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Non-blocking Brigadier suggestion providers backed by online players,
 * cached {@link ClaimPlayer} identities, and Paper's local usercache lookup
 * instead of iterating {@code Bukkit.getOfflinePlayers()}.
 */
public final class OfflinePlayerSuggestions {

    private static final List<String> COMMON_AMOUNTS = List.of("1", "5", "10", "20", "50", "100");
    private static final List<String> SELECTORS = List.of("@p", "@s", "@r", "@a");
    private static final List<String> BOOLEAN_STATES = List.of("true", "false");

    private OfflinePlayerSuggestions() {
    }

    public static SuggestionProvider<CommandSourceStack> playersOnly() {
        return (ctx, builder) -> {
            suggestKnownPlayers(builder.getRemaining(), builder);
            return builder.buildFuture();
        };
    }

    public static SuggestionProvider<CommandSourceStack> withSelectors() {
        return (ctx, builder) -> {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (String selector : SELECTORS) {
                if (selector.startsWith(remaining)) {
                    builder.suggest(selector);
                }
            }
            suggestKnownPlayers(builder.getRemaining(), builder);
            return builder.buildFuture();
        };
    }

    public static SuggestionProvider<CommandSourceStack> adminChunk() {
        return (ctx, builder) -> {
            String remaining = builder.getRemaining();
            int lastSpace = remaining.lastIndexOf(' ');
            if (lastSpace == -1) {
                String lower = remaining.toLowerCase(Locale.ROOT);
                for (String selector : SELECTORS) {
                    if (selector.startsWith(lower)) builder.suggest(selector);
                }
                for (String amount : COMMON_AMOUNTS) {
                    if (amount.startsWith(lower)) builder.suggest(amount);
                }
                suggestKnownPlayers(remaining, builder);
                return CompletableFuture.completedFuture(builder.build());
            }

            String prefix = remaining.substring(0, lastSpace + 1);
            String firstToken = remaining.substring(0, lastSpace).trim();
            String tail = remaining.substring(lastSpace + 1).toLowerCase(Locale.ROOT);

            if (isPositiveInt(firstToken)) {
                for (String selector : SELECTORS) {
                    if (selector.startsWith(tail)) builder.suggest(prefix + selector);
                }
                for (String name : collectKnownNames(tail)) {
                    builder.suggest(prefix + name);
                }
            } else {
                for (String amount : COMMON_AMOUNTS) {
                    if (amount.startsWith(tail)) builder.suggest(prefix + amount);
                }
            }
            return builder.buildFuture();
        };
    }

    public static SuggestionProvider<CommandSourceStack> decayExempt() {
        return (ctx, builder) -> {
            String remaining = builder.getRemaining();
            int lastSpace = remaining.lastIndexOf(' ');
            if (lastSpace == -1) {
                String lower = remaining.toLowerCase(Locale.ROOT);
                for (String selector : SELECTORS) {
                    if (selector.startsWith(lower)) builder.suggest(selector);
                }
                suggestKnownPlayers(remaining, builder);
                return builder.buildFuture();
            }
            String prefix = remaining.substring(0, lastSpace + 1);
            String tail = remaining.substring(lastSpace + 1).toLowerCase(Locale.ROOT);
            for (String state : BOOLEAN_STATES) {
                if (state.startsWith(tail)) {
                    builder.suggest(prefix + state);
                }
            }
            return builder.buildFuture();
        };
    }

    private static void suggestKnownPlayers(String token, com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        String lower = token != null ? token.toLowerCase(Locale.ROOT) : "";
        for (String name : collectKnownNames(lower)) {
            builder.suggest(name);
        }
    }

    private static Set<String> collectKnownNames(String lowerPrefix) {
        Set<String> names = new LinkedHashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(lowerPrefix)) {
                names.add(p.getName());
            }
        }
        LandClaimPlugin plugin = LandClaimPlugin.getInstance();
        if (plugin != null && plugin.getCacheManager() != null) {
            for (ClaimPlayer cp : plugin.getCacheManager().getPlayerCache().asMap().values()) {
                String cachedName = cp.getLastKnownName();
                if (cachedName != null && cachedName.toLowerCase(Locale.ROOT).startsWith(lowerPrefix)) {
                    names.add(cachedName);
                }
            }
        }
        if (lowerPrefix.length() >= 2) {
            OfflinePlayer exact = Bukkit.getOfflinePlayerIfCached(lowerPrefix);
            if (exact != null && exact.getName() != null) {
                names.add(exact.getName());
            }
        }
        return names;
    }

    private static boolean isPositiveInt(String s) {
        if (s == null || s.isEmpty()) return false;
        try {
            return Integer.parseInt(s) > 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
