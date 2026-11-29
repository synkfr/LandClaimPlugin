package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.gui.dialog.ClaimDialogs;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Handles: /claim abandon.
 */
public class AbandonCommand implements LandClaimCommand {

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        claimRoot.then(Commands.literal("abandon")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.abandon", this::handleAbandon)));
    }

    private void handleAbandon(LandClaimPlugin plugin, Player player) {
        ConfigManager configManager = plugin.getConfigManager();
        ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("no-profile"));
            return;
        }
        if (!profile.isOwner(player.getUniqueId())) {
            player.sendMessage(configManager.getMessage("not-owner"));
            return;
        }
        if (plugin.getClaimManager().isClaimLocked(player, profile)) {
            return;
        }
        ClaimDialogs.confirm(
                plugin,
                player,
                configManager.getRawTemplate("gui.confirm-abandon-all"),
                configManager.getRawTemplate("bedrock.geyser-abandon-content"),
                () -> performAbandon(plugin, player, profile),
                () -> player.sendMessage(configManager.getMessage("gui.operation-cancelled")));
    }

    private void performAbandon(LandClaimPlugin plugin, Player player, ClaimProfile profile) {
        UUID playerId = player.getUniqueId();
        if (!profile.isOwner(playerId)) {
            player.sendMessage(plugin.getConfigManager().getMessage("not-owner"));
            return;
        }
        if (plugin.getClaimManager().isClaimLocked(player, profile)) {
            return;
        }
        int chunksDeleted = plugin.getClaimManager().abandonProfile(profile.getProfileId());
        player.sendMessage(plugin.getConfigManager().getMessage("profile-abandoned",
                "<chunks>", String.valueOf(chunksDeleted)));

        plugin.getVisualizationManager().invalidateCache(profile.getProfileId());
        plugin.getHookManager().refreshMapHooks();
        plugin.getListenerManager().getEventListener().updatePlayerClaimCache(player);
    }
}
