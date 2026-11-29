package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.util.PlayerLookup;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;

/**
 * Handles: /claim trust list/invite/accept/deny/remove.
 */
public class TrustCommand implements LandClaimCommand {

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        claimRoot.then(Commands.literal("trust")
                .then(Commands.literal("list")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.trust", this::handleList)))
                .then(Commands.literal("invite")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(OfflinePlayerSuggestions.playersOnly())
                                .executes(ctx -> {
                                    String targetName = StringArgumentType.getString(ctx, "player");
                                    return CommandHandler.runPlayer(ctx, "landclaim.trust",
                                            (plugin, player) -> handleInvite(plugin, player, targetName));
                                })))
                .then(Commands.literal("accept")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.trust", this::handleAccept)))
                .then(Commands.literal("deny")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.trust", this::handleDeny)))
                .then(Commands.literal("remove")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(OfflinePlayerSuggestions.playersOnly())
                                .executes(ctx -> {
                                    String targetName = StringArgumentType.getString(ctx, "player");
                                    return CommandHandler.runPlayer(ctx, "landclaim.trust",
                                            (plugin, player) -> handleRemove(plugin, player, targetName));
                                }))));
    }

    private void handleList(LandClaimPlugin plugin, Player player) {
        ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
        ConfigManager configManager = plugin.getConfigManager();
        if (profile == null) {
            player.sendMessage(configManager.getMessage("no-profile"));
            return;
        }
        var trusted = profile.getTrustedPlayerFlags();
        if (trusted.isEmpty()) {
            player.sendMessage(configManager.getMessage("trust-list-empty"));
            return;
        }
        player.sendMessage(configManager.getMessage("trust-list-header"));
        for (UUID trustedId : trusted.keySet()) {
            Set<String> flags = trusted.get(trustedId);
            player.sendMessage(configManager.getMessage("trust-list-entry",
                    "<player>", PlayerLookup.resolveName(trustedId),
                    "<flags>", String.join(", ", flags)));
        }
    }

    private void handleInvite(LandClaimPlugin plugin, Player player, String targetName) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("no-profile"));
            return;
        }
        if (!profile.isOwner(player.getUniqueId())) {
            player.sendMessage(configManager.getMessage("not-owner"));
            return;
        }
        Player target = Bukkit.getPlayer(targetName);
        if (target == null) {
            player.sendMessage(configManager.getMessage("player-not-online"));
            return;
        }
        UUID targetId = target.getUniqueId();
        if (profile.isOwner(targetId)) {
            player.sendMessage(configManager.getMessage("cannot-trust-self"));
            return;
        }
        if (profile.isTrusted(targetId)) {
            player.sendMessage(configManager.getMessage("already-trusted"));
            return;
        }
        claimManager.sendTrustInvite(player, target, profile);
    }

    private void handleAccept(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        UUID playerId = player.getUniqueId();
        UUID ownerId = claimManager.getAndRemoveTrustInvite(playerId);
        if (ownerId == null) {
            player.sendMessage(configManager.getMessage("no-pending-trust-invite"));
            return;
        }
        ClaimProfile profile = claimManager.getProfile(ownerId);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("invite-expired"));
            return;
        }
        profile.addTrustedPlayer(playerId);
        plugin.getCacheManager().getProfileCache().put(ownerId, profile);
        claimManager.saveAndSync(profile);

        player.sendMessage(configManager.getMessage("trust-invite-accepted"));
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) {
            owner.sendMessage(configManager.getMessage("trust-added", "<player>", player.getName()));
        }
    }

    private void handleDeny(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        UUID ownerId = claimManager.getAndRemoveTrustInvite(player.getUniqueId());
        if (ownerId == null) {
            player.sendMessage(configManager.getMessage("no-pending-trust-invite"));
            return;
        }
        player.sendMessage(configManager.getMessage("trust-invite-denied"));
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) {
            owner.sendMessage(configManager.getMessage("trust-invite-was-denied", "<player>", player.getName()));
        }
    }

    private void handleRemove(LandClaimPlugin plugin, Player player, String targetName) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("no-profile"));
            return;
        }
        if (!profile.isOwner(player.getUniqueId())) {
            player.sendMessage(configManager.getMessage("not-owner"));
            return;
        }
        UUID targetId = resolveTrustedUuid(profile, targetName);
        if (targetId == null || !profile.isTrusted(targetId)) {
            player.sendMessage(configManager.getMessage("not-trusted"));
            return;
        }
        profile.removeTrustedPlayer(targetId);
        plugin.getCacheManager().getProfileCache().put(profile.getProfileId(), profile);
        claimManager.saveAndSync(profile);

        player.sendMessage(configManager.getMessage("trust-removed", "<player>", targetName));
    }

    private static UUID resolveTrustedUuid(ClaimProfile profile, String targetName) {
        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null) {
            return online.getUniqueId();
        }
        for (UUID trustedId : profile.getTrustedPlayerFlags().keySet()) {
            if (PlayerLookup.resolveName(trustedId).equalsIgnoreCase(targetName)) {
                return trustedId;
            }
        }
        return PlayerLookup.resolveCachedUuid(targetName);
    }
}
