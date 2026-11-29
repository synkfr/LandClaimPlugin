package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.UUID;

/**
 * Brigadier suggestion provider listing claim names that the executing player
 * currently belongs to as a member or trusted player.
 */
public final class ClaimLeaveSuggestions {

    private ClaimLeaveSuggestions() {
    }

    public static SuggestionProvider<CommandSourceStack> suggest() {
        return (ctx, builder) -> {
            if (!(ctx.getSource().getSender() instanceof Player player)) {
                return builder.buildFuture();
            }
            LandClaimPlugin plugin = LandClaimPlugin.getInstance();
            if (plugin == null || plugin.getClaimManager() == null) {
                return builder.buildFuture();
            }
            UUID playerId = player.getUniqueId();
            String prefix = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (ClaimProfile profile : plugin.getClaimManager().getAllProfiles()) {
                if (profile.isMember(playerId) || profile.isTrusted(playerId)) {
                    String name = profile.getName();
                    if (name != null && !name.isEmpty() && name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        builder.suggest(name);
                    }
                }
            }
            return builder.buildFuture();
        };
    }
}
