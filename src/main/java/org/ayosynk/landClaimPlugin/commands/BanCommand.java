package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.gui.dialog.ClaimDialogs;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.util.PlayerLookup;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Handles: /claim ban <player>, /claim unban <player>, /claim banlist.
 */
public class BanCommand implements LandClaimCommand {

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        claimRoot.then(Commands.literal("ban")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(OfflinePlayerSuggestions.playersOnly())
                        .executes(ctx -> {
                            String targetName = StringArgumentType.getString(ctx, "player");
                            return CommandHandler.runPlayer(ctx, "landclaim.ban",
                                    (plugin, player) -> handleBan(plugin, player, targetName));
                        })));

        claimRoot.then(Commands.literal("unban")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(OfflinePlayerSuggestions.playersOnly())
                        .executes(ctx -> {
                            String targetName = StringArgumentType.getString(ctx, "player");
                            return CommandHandler.runPlayer(ctx, "landclaim.ban",
                                    (plugin, player) -> handleUnban(plugin, player, targetName));
                        })));

        claimRoot.then(Commands.literal("banlist")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.ban", this::handleBanList)));
    }

    private void handleBan(LandClaimPlugin plugin, Player player, String targetName) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(cm.getMessage("no-profile"));
            return;
        }
        if (!profile.isOwner(player.getUniqueId())) {
            player.sendMessage(cm.getMessage("not-owner"));
            return;
        }
        UUID targetId = resolveTargetId(targetName);
        if (targetId == null) {
            player.sendMessage(cm.getMessage("player-not-found"));
            return;
        }
        if (profile.isOwner(targetId)) {
            player.sendMessage(cm.getMessage("cannot-ban-self"));
            return;
        }
        if (profile.isBanned(targetId)) {
            player.sendMessage(cm.getMessage("already-banned",
                    "<player>", PlayerLookup.resolveName(targetId)));
            return;
        }
        applyBan(plugin, player, profile, targetId, targetName);
    }

    private void handleUnban(LandClaimPlugin plugin, Player player, String targetName) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(cm.getMessage("no-profile"));
            return;
        }
        if (!profile.isOwner(player.getUniqueId())) {
            player.sendMessage(cm.getMessage("not-owner"));
            return;
        }
        UUID targetId = resolveBannedId(profile, targetName);
        if (targetId == null) {
            player.sendMessage(cm.getMessage("player-not-found"));
            return;
        }
        String resolvedName = PlayerLookup.resolveName(targetId);
        if (!profile.isBanned(targetId)) {
            player.sendMessage(cm.getMessage("not-banned", "<player>", resolvedName));
            return;
        }
        profile.removeBannedPlayer(targetId);
        plugin.getCacheManager().getProfileCache().put(profile.getProfileId(), profile);
        claimManager.saveAndSync(profile);

        player.sendMessage(cm.getMessage("player-unbanned", "<player>", resolvedName));
        Player target = Bukkit.getPlayer(targetId);
        if (target != null) {
            target.sendMessage(cm.getMessage("unbanned-by-owner", "<owner>", player.getName()));
        }
    }

    private void handleBanList(LandClaimPlugin plugin, Player player) {
        ConfigManager cm = plugin.getConfigManager();
        ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(cm.getMessage("no-profile"));
            return;
        }
        if (!profile.isOwner(player.getUniqueId())) {
            player.sendMessage(cm.getMessage("not-owner"));
            return;
        }
        var banned = profile.getBannedPlayers();
        if (banned.isEmpty()) {
            player.sendMessage(cm.getMessage("banlist-empty"));
            return;
        }
        player.sendMessage(cm.getMessage("banlist-header"));
        for (UUID bannedId : banned) {
            player.sendMessage(cm.getMessage("banlist-entry", "<player>", PlayerLookup.resolveName(bannedId)));
        }
    }

    public void applyBan(LandClaimPlugin plugin, Player owner, ClaimProfile profile, UUID targetId, String targetName) {
        ConfigManager cm = plugin.getConfigManager();
        ClaimDialogs.confirm(
                plugin,
                owner,
                cm.getRawTemplate("gui.confirm-ban", "<player>", targetName),
                cm.getRawTemplate("bedrock.geyser-ban-content", "<player>", targetName),
                () -> finishBan(plugin, owner, profile, targetId, targetName),
                () -> owner.sendMessage(cm.getMessage("gui.operation-cancelled")));
    }

    public static void finishBan(LandClaimPlugin plugin, Player owner, ClaimProfile profile, UUID targetId, String targetName) {
        profile.addBannedPlayer(targetId);
        profile.removeMember(targetId);
        profile.removeTrustedPlayer(targetId);

        plugin.getCacheManager().getProfileCache().put(profile.getProfileId(), profile);
        plugin.getClaimManager().saveAndSync(profile);

        owner.sendMessage(plugin.getConfigManager().getMessage("player-banned", "<player>", targetName));

        Player target = Bukkit.getPlayer(targetId);
        if (target != null) {
            target.sendMessage(plugin.getConfigManager().getMessage("banned-from-claim",
                    "<owner>", owner.getName()));
            plugin.getListenerManager().getEventListener().ejectBannedPlayer(target, profile);
        }
    }

    private static UUID resolveTargetId(String name) {
        Player online = Bukkit.getPlayer(name);
        if (online != null) return online.getUniqueId();
        UUID cached = PlayerLookup.resolveCachedUuid(name);
        if (cached != null) return cached;
        OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
        if (offline.hasPlayedBefore() || offline.isOnline()) {
            return offline.getUniqueId();
        }
        return null;
    }

    private static UUID resolveBannedId(ClaimProfile profile, String targetName) {
        for (UUID bannedId : profile.getBannedPlayers()) {
            if (PlayerLookup.resolveName(bannedId).equalsIgnoreCase(targetName)) {
                return bannedId;
            }
        }
        return resolveTargetId(targetName);
    }
}
