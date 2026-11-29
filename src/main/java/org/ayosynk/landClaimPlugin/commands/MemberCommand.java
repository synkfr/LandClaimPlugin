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

import java.util.Map;
import java.util.UUID;

/**
 * Handles: /claim member list/invite/kick, /claim accept, /claim deny.
 */
public class MemberCommand implements LandClaimCommand {

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        claimRoot.then(Commands.literal("member")
                .then(Commands.literal("list")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.member", this::handleList)))
                .then(Commands.literal("invite")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(OfflinePlayerSuggestions.playersOnly())
                                .executes(ctx -> {
                                    String targetName = StringArgumentType.getString(ctx, "player");
                                    return CommandHandler.runPlayer(ctx, "landclaim.member",
                                            (plugin, player) -> handleInvite(plugin, player, targetName));
                                })))
                .then(Commands.literal("kick")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(OfflinePlayerSuggestions.playersOnly())
                                .executes(ctx -> {
                                    String targetName = StringArgumentType.getString(ctx, "player");
                                    return CommandHandler.runPlayer(ctx, "landclaim.member",
                                            (plugin, player) -> handleKick(plugin, player, targetName));
                                }))));

        claimRoot.then(Commands.literal("accept")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.member", this::handleAccept)));

        claimRoot.then(Commands.literal("deny")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.member", this::handleDeny)));
    }

    private void handleList(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("no-profile"));
            return;
        }
        var members = profile.getMemberRoles();
        if (members.isEmpty()) {
            player.sendMessage(configManager.getMessage("member-list-empty"));
            return;
        }
        player.sendMessage(configManager.getMessage("member-list-header"));
        for (Map.Entry<UUID, String> entry : members.entrySet()) {
            player.sendMessage(configManager.getMessage("member-list-entry",
                    "<player>", PlayerLookup.resolveName(entry.getKey()),
                    "<role>", entry.getValue()));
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
        if (!profile.isOwner(player.getUniqueId()) && !player.hasPermission("landclaim.admin")) {
            player.sendMessage(configManager.getMessage("not-owner"));
            return;
        }
        Player target = Bukkit.getPlayer(targetName);
        if (target == null) {
            player.sendMessage(configManager.getMessage("player-not-online"));
            return;
        }
        UUID targetId = target.getUniqueId();
        if (profile.isOwner(targetId) || profile.isMember(targetId)) {
            player.sendMessage(configManager.getMessage("already-in-claim"));
            return;
        }
        if (!claimManager.canCreateProfile(targetId)) {
            player.sendMessage(configManager.getMessage("target-already-in-claim",
                    "<player>", target.getName()));
            return;
        }
        int maxMembers = configManager.getPluginConfig().limits.maxClaimMembers + profile.getBonusMemberSlots();
        if (profile.getMemberRoles().size() >= maxMembers && !player.hasPermission("landclaim.admin")) {
            player.sendMessage(configManager.getMessage("members.limit-reached",
                    "<limit>", String.valueOf(maxMembers)));
            return;
        }
        claimManager.sendMemberInvite(player, target, profile);
    }

    private void handleKick(LandClaimPlugin plugin, Player player, String targetName) {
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
        UUID targetId = resolveMemberUuid(profile, targetName);
        if (targetId == null || !profile.isMember(targetId)) {
            player.sendMessage(configManager.getMessage("not-a-member", "<player>", targetName));
            return;
        }
        profile.removeMember(targetId);
        plugin.getCacheManager().getProfileCache().put(profile.getProfileId(), profile);
        claimManager.saveAndSync(profile);

        player.sendMessage(configManager.getMessage("member-kicked", "<player>", targetName));
        Player target = Bukkit.getPlayer(targetId);
        if (target != null) {
            target.sendMessage(configManager.getMessage("you-were-kicked", "<owner>", player.getName()));
        }
    }

    private void handleAccept(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        UUID playerId = player.getUniqueId();
        UUID ownerId = claimManager.getAndRemoveMemberInvite(playerId);
        if (ownerId == null) {
            player.sendMessage(configManager.getMessage("no-pending-invite"));
            return;
        }
        ClaimProfile profile = claimManager.getProfile(ownerId);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("invite-expired"));
            return;
        }
        int currentMemberships = claimManager.getMemberProfiles(playerId).size();
        int maxMemberships = configManager.getMaxMemberships();
        if (currentMemberships >= maxMemberships && !player.hasPermission("landclaim.admin")) {
            player.sendMessage(configManager.getMessage("members.membership-limit-reached",
                    "<limit>", String.valueOf(maxMemberships)));
            return;
        }
        profile.setMemberRole(playerId, "Member");
        plugin.getCacheManager().getProfileCache().put(ownerId, profile);
        claimManager.saveAndSync(profile);

        player.sendMessage(configManager.getMessage("invite-accepted",
                "<owner>", PlayerLookup.resolveName(ownerId)));
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) {
            owner.sendMessage(configManager.getMessage("member-joined", "<player>", player.getName()));
        }
    }

    private void handleDeny(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        UUID ownerId = claimManager.getAndRemoveMemberInvite(player.getUniqueId());
        if (ownerId == null) {
            player.sendMessage(configManager.getMessage("no-pending-invite"));
            return;
        }
        player.sendMessage(configManager.getMessage("invite-denied"));
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) {
            owner.sendMessage(configManager.getMessage("invite-was-denied", "<player>", player.getName()));
        }
    }

    private static UUID resolveMemberUuid(ClaimProfile profile, String targetName) {
        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null) {
            return online.getUniqueId();
        }
        for (UUID memberId : profile.getMemberRoles().keySet()) {
            if (PlayerLookup.resolveName(memberId).equalsIgnoreCase(targetName)) {
                return memberId;
            }
        }
        return PlayerLookup.resolveCachedUuid(targetName);
    }
}
