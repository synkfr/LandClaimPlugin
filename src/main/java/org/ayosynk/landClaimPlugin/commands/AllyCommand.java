package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Handles: /claim ally invite/accept/deny/remove.
 */
public class AllyCommand implements LandClaimCommand {

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        claimRoot.then(Commands.literal("ally")
                .then(Commands.literal("invite")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    return CommandHandler.runPlayer(ctx, "landclaim.ally",
                                            (plugin, player) -> handleInvite(plugin, player, name));
                                })))
                .then(Commands.literal("accept")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.ally", (plugin, player) ->
                                player.sendMessage(plugin.getConfigManager().getMessage("specify-ally-name"))))
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    return CommandHandler.runPlayer(ctx, "landclaim.ally",
                                            (plugin, player) -> handleAccept(plugin, player, name));
                                })))
                .then(Commands.literal("deny")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    return CommandHandler.runPlayer(ctx, "landclaim.ally",
                                            (plugin, player) -> handleDeny(plugin, player, name));
                                })))
                .then(Commands.literal("remove")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    return CommandHandler.runPlayer(ctx, "landclaim.ally",
                                            (plugin, player) -> handleRemove(plugin, player, name));
                                }))));
    }

    private void handleInvite(LandClaimPlugin plugin, Player player, String targetName) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        ClaimProfile senderProfile = claimManager.getActiveProfile(player);
        if (senderProfile == null) {
            player.sendMessage(configManager.getMessage("not-owner"));
            return;
        }
        ClaimProfile targetProfile = claimManager.getProfileByNameOrOwner(targetName);
        if (targetProfile == null) {
            player.sendMessage(configManager.getMessage("claim-not-found"));
            return;
        }
        if (senderProfile.getProfileId().equals(targetProfile.getProfileId())) {
            player.sendMessage(configManager.getMessage("cannot-ally-self"));
            return;
        }
        if (senderProfile.hasAlly(targetProfile.getProfileId())) {
            player.sendMessage(configManager.getMessage("already-allied"));
            return;
        }
        claimManager.sendAllyInvite(player, targetProfile);
    }

    private void handleAccept(LandClaimPlugin plugin, Player player, String targetName) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("not-owner"));
            return;
        }
        ClaimProfile senderProfile = claimManager.getProfileByNameOrOwner(targetName);
        if (senderProfile == null || !claimManager.hasAllyInvite(profile.getProfileId(), senderProfile.getProfileId())) {
            player.sendMessage(configManager.getMessage("no-ally-invite-from", "<name>", targetName));
            return;
        }
        profile.addAlly(senderProfile.getProfileId());
        senderProfile.addAlly(profile.getProfileId());
        claimManager.removeAllyInvite(profile.getProfileId(), senderProfile.getProfileId());
        claimManager.saveAndSync(profile);
        claimManager.saveAndSync(senderProfile);

        player.sendMessage(configManager.getMessage("ally-accepted", "<name>", senderProfile.getName()));
        Player senderOwner = Bukkit.getPlayer(senderProfile.getOwnerId());
        if (senderOwner != null && senderOwner.isOnline()) {
            senderOwner.sendMessage(configManager.getMessage("ally-accepted-target", "<name>", profile.getName()));
        }
    }

    private void handleDeny(LandClaimPlugin plugin, Player player, String targetName) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("not-owner"));
            return;
        }
        ClaimProfile senderProfile = claimManager.getProfileByNameOrOwner(targetName);
        if (senderProfile == null || !claimManager.hasAllyInvite(profile.getProfileId(), senderProfile.getProfileId())) {
            player.sendMessage(configManager.getMessage("no-ally-invite-from", "<name>", targetName));
            return;
        }
        claimManager.removeAllyInvite(profile.getProfileId(), senderProfile.getProfileId());
        player.sendMessage(configManager.getMessage("ally-denied", "<name>", senderProfile.getName()));
    }

    private void handleRemove(LandClaimPlugin plugin, Player player, String targetName) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("not-owner"));
            return;
        }
        ClaimProfile targetProfile = claimManager.getProfileByNameOrOwner(targetName);
        if (targetProfile == null || !profile.hasAlly(targetProfile.getProfileId())) {
            player.sendMessage(configManager.getMessage("not-allied"));
            return;
        }
        profile.removeAlly(targetProfile.getProfileId());
        targetProfile.removeAlly(profile.getProfileId());
        claimManager.saveAndSync(profile);
        claimManager.saveAndSync(targetProfile);
        player.sendMessage(configManager.getMessage("ally-removed", "<name>", targetProfile.getName()));
    }
}
