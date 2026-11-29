package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.configuration.PluginMeta;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.gui.GuiHelper;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.managers.VisualizationManager;
import org.ayosynk.landClaimPlugin.managers.WarpManager;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Central Paper Brigadier command coordinator and player command-mode state holder.
 *
 * <p>Command nodes are registered during {@code PluginBootstrap} via
 * {@link #registerCommands(Commands, PluginMeta)} and resolve active plugin managers at
 * invocation time, working uniformly on Paper and Folia without Cloud shading or a separate
 * command worker pool.</p>
 */
public class CommandHandler {

    private final Map<UUID, Boolean> autoClaimPlayers = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> autoUnclaimPlayers = new ConcurrentHashMap<>();

    public CommandHandler(LandClaimPlugin plugin, ClaimManager claimManager,
            ConfigManager configManager, VisualizationManager visualizationManager,
            WarpManager warpManager) {
    }

    public static void registerCommands(Commands registrar, PluginMeta pluginMeta) {
        LiteralArgumentBuilder<CommandSourceStack> claimRoot = Commands.literal("claim");

        new ClaimCommand().register(claimRoot);
        new AdminCommand().register(claimRoot);

        List<LandClaimCommand> groups = List.of(
                new MemberCommand(),
                new TrustCommand(),
                new AllyCommand(),
                new AbandonCommand(),
                new BanCommand(),
                new UnstuckCommand(),
                new BuyCommand(),
                new SellCommand());
        for (LandClaimCommand group : groups) {
            group.register(claimRoot);
        }

        registrar.register(pluginMeta, claimRoot.build(),
                "Main LandClaimPlugin management command",
                List.of("c", "landclaim"));

        UnclaimCommand.registerTopLevel(registrar, pluginMeta);
    }

    // --- Shared Brigadier execution guards ---

    public static int runPlayer(CommandContext<CommandSourceStack> ctx, String permission,
            BiConsumer<LandClaimPlugin, Player> action) {
        return runPlayer(ctx, permission, true, action);
    }

    public static int runPlayer(CommandContext<CommandSourceStack> ctx, String permission,
            boolean checkCombat, BiConsumer<LandClaimPlugin, Player> action) {
        LandClaimPlugin plugin = LandClaimPlugin.getInstance();
        if (plugin == null || !plugin.isEnabled()) {
            return 0;
        }
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player player)) {
            return 0;
        }
        if (checkCombat && plugin.getCombatManager().isInCombat(player)) {
            player.sendMessage(plugin.getConfigManager().getMessage("in-combat"));
            return 0;
        }
        if (permission != null && !GuiHelper.checkPermission(player, permission, plugin)) {
            return 0;
        }
        action.accept(plugin, player);
        return 1;
    }

    public static int runSender(CommandContext<CommandSourceStack> ctx, String permission,
            BiConsumer<LandClaimPlugin, CommandSender> action) {
        LandClaimPlugin plugin = LandClaimPlugin.getInstance();
        if (plugin == null || !plugin.isEnabled()) {
            return 0;
        }
        CommandSender sender = ctx.getSource().getSender();
        if (sender instanceof Player player && plugin.getCombatManager().isInCombat(player)) {
            player.sendMessage(plugin.getConfigManager().getMessage("in-combat"));
            return 0;
        }
        if (permission != null && !sender.hasPermission(permission)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("access-denied"));
            return 0;
        }
        action.accept(plugin, sender);
        return 1;
    }

    // --- Auto-claim / auto-unclaim player toggles ---

    public boolean isAutoClaimEnabled(UUID playerId) {
        return autoClaimPlayers.getOrDefault(playerId, false);
    }

    public boolean isAutoUnclaimEnabled(UUID playerId) {
        return autoUnclaimPlayers.getOrDefault(playerId, false);
    }

    public void toggleAutoClaim(Player player) {
        boolean newValue = !autoClaimPlayers.getOrDefault(player.getUniqueId(), false);
        autoClaimPlayers.put(player.getUniqueId(), newValue);
        LandClaimPlugin plugin = LandClaimPlugin.getInstance();
        if (plugin != null) {
            player.sendMessage(plugin.getConfigManager().getMessage(
                    newValue ? "auto-claim-enabled" : "auto-claim-disabled"));
        }
    }

    public void toggleAutoUnclaim(Player player) {
        boolean newValue = !autoUnclaimPlayers.getOrDefault(player.getUniqueId(), false);
        autoUnclaimPlayers.put(player.getUniqueId(), newValue);
        LandClaimPlugin plugin = LandClaimPlugin.getInstance();
        if (plugin != null) {
            player.sendMessage(plugin.getConfigManager().getMessage(
                    newValue ? "auto-unclaim-enabled" : "auto-unclaim-disabled"));
        }
    }

    public void cleanupPlayer(UUID playerId) {
        autoClaimPlayers.remove(playerId);
        autoUnclaimPlayers.remove(playerId);
    }

    public void shutdown() {
        autoClaimPlayers.clear();
        autoUnclaimPlayers.clear();
    }
}
