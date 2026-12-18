package org.ayosynk.landClaimPlugin.listeners;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.managers.PermissionResolver;

import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.util.FoliaScheduler;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class EventListener implements Listener {

    private final LandClaimPlugin plugin;
    private final ClaimManager claimManager;
    private final ConfigManager configManager;
    private final Map<UUID, ChunkPosition> lastChunkMap = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastActionBarMap = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> lastClaimStatusMap = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastPlayerStatusMap = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> chatNotifyPreferences = new ConcurrentHashMap<>();

    public EventListener(LandClaimPlugin plugin, ClaimManager claimManager,
            ConfigManager configManager) {
        this.plugin = plugin;
        this.claimManager = claimManager;
        this.configManager = configManager;

        startActionBarTask();
    }

    private void startActionBarTask() {
        int interval = configManager.getActionBarUpdateInterval();
        // Folia: dispatch per-player work to each player's region thread.
        // Paper: a single global timer that iterates online players.
        // Initial delay is 1 tick (not 0): Folia's GlobalRegionScheduler.runAtFixedRate
        // rejects delays <= 0. On Paper, delay=1 just means "fire next tick" — same effect.
        FoliaScheduler.runPlayerTaskTimer(plugin, this::updateActionBar, 1L, interval);
    }

    private void updateActionBar(Player player) {
        UUID playerId = player.getUniqueId();
        ChunkPosition currentPos = new ChunkPosition(player.getLocation().getChunk());
        ChunkPosition lastPos = lastChunkMap.get(playerId);

        boolean isClaimed = claimManager.isChunkClaimed(currentPos);
        ClaimProfile newProfile = claimManager.getProfileAt(currentPos);

        String currentStatus;
        if (!isClaimed || newProfile == null) {
            currentStatus = "wilderness";
        } else {
            UUID profileId = newProfile.getProfileId();
            String relation = PermissionResolver.getPlayerStatus(newProfile, playerId);
            boolean isAdmin = player.hasPermission("landclaim.admin");
            boolean isOwner = playerId.equals(newProfile.getOwnerId());
            currentStatus = (profileId != null ? profileId.toString() : "null") + ":" + (isOwner ? "owner" : (isAdmin ? "admin" : relation));
        }

        String lastStatus = lastPlayerStatusMap.get(playerId);
        boolean chunkChanged = lastPos == null || !currentPos.equals(lastPos);
        boolean statusChanged = lastStatus == null || !currentStatus.equals(lastStatus);
        boolean isClaimedChanged = lastClaimStatusMap.get(playerId) == null || isClaimed != lastClaimStatusMap.get(playerId);
        boolean changed = chunkChanged || statusChanged || isClaimedChanged;

        // If chunk, claim status, or relationship status changed, compute the new actionbar string and handle titles
        if (changed) {
            ClaimProfile oldProfile = lastPos != null ? claimManager.getProfileAt(lastPos) : null;

            // Handle entry/leave titles if transitioning between different claims or wilderness
            if (oldProfile != newProfile) {
                // Fire PlayerLeaveClaimEvent if leaving a claim
                if (oldProfile != null) {
                    org.ayosynk.landClaimPlugin.api.event.PlayerLeaveClaimEvent leaveEvent = new org.ayosynk.landClaimPlugin.api.event.PlayerLeaveClaimEvent(player, oldProfile, currentPos, newProfile);
                    Bukkit.getPluginManager().callEvent(leaveEvent);
                }

                // Fire PlayerEnterClaimEvent if entering a claim
                if (newProfile != null) {
                    org.ayosynk.landClaimPlugin.api.event.PlayerEnterClaimEvent enterEvent = new org.ayosynk.landClaimPlugin.api.event.PlayerEnterClaimEvent(player, newProfile, currentPos, oldProfile);
                    Bukkit.getPluginManager().callEvent(enterEvent);
                }

                var display = configManager.getPluginConfig().display;
                net.kyori.adventure.title.Title.Times times = net.kyori.adventure.title.Title.Times.times(
                        java.time.Duration.ofMillis(Math.max(0, display.titleFadeInMs)),
                        java.time.Duration.ofMillis(Math.max(0, display.titleStayMs)),
                        java.time.Duration.ofMillis(Math.max(0, display.titleFadeOutMs)));

                if (oldProfile != null && oldProfile.isEnterTitleEnabled()) {
                    String ownerName = oldProfile.getColoredOwnerName();
                    String claimName = oldProfile.getColoredName();
                    String leaveTxt = oldProfile.getLeaveTitle()
                            .replace("<owner>", ownerName)
                            .replace("<claim>", claimName)
                            .replace("<name>", claimName);
                    Component leaveComp = MiniMessage.miniMessage().deserialize(leaveTxt);
                    boolean leaveSub = "SUBTITLE".equalsIgnoreCase(oldProfile.getLeaveTitleMode());
                    player.showTitle(net.kyori.adventure.title.Title.title(
                            leaveSub ? Component.empty() : leaveComp,
                            leaveSub ? leaveComp : Component.empty(),
                            times));
                }

                if (newProfile != null && newProfile.isEnterTitleEnabled()) {
                    String ownerName = newProfile.getColoredOwnerName();
                    String claimName = newProfile.getColoredName();
                    String enterTxt = newProfile.getEnterTitle()
                            .replace("<owner>", ownerName)
                            .replace("<claim>", claimName)
                            .replace("<name>", claimName);
                    Component enterComp = MiniMessage.miniMessage().deserialize(enterTxt);
                    boolean enterSub = "SUBTITLE".equalsIgnoreCase(newProfile.getEnterTitleMode());
                    player.showTitle(net.kyori.adventure.title.Title.title(
                            enterSub ? Component.empty() : enterComp,
                            enterSub ? enterComp : Component.empty(),
                            times));
                }

                if (isChatNotifyEnabled(playerId)) {
                    if (oldProfile != null) {
                        String rawLeave = configManager.getMessagesConfig().chatNotifications.claimLeaveChat;
                        if (rawLeave != null && !rawLeave.isBlank()) {
                            player.sendMessage(configManager.getMessage("claim-leave-chat",
                                    "<owner>", oldProfile.getColoredOwnerName(),
                                    "<claim>", oldProfile.getColoredName(),
                                    "<name>", oldProfile.getColoredName()));
                        }
                    }
                    if (newProfile != null) {
                        String rawEnter = configManager.getMessagesConfig().chatNotifications.claimEnterChat;
                        if (rawEnter != null && !rawEnter.isBlank()) {
                            player.sendMessage(configManager.getMessage("claim-enter-chat",
                                    "<owner>", newProfile.getColoredOwnerName(),
                                    "<claim>", newProfile.getColoredName(),
                                    "<name>", newProfile.getColoredName()));
                        }
                    } else if (oldProfile != null) {
                        String rawWild = configManager.getMessagesConfig().chatNotifications.wildernessEnterChat;
                        if (rawWild != null && !rawWild.isBlank()) {
                            player.sendMessage(configManager.getMessage("wilderness-enter-chat"));
                        }
                    }
                }

                if (plugin.getLocatorBarManager() != null) {
                    plugin.getLocatorBarManager().updatePlayer(player, newProfile);
                }
            }

            lastChunkMap.put(playerId, currentPos);
            lastClaimStatusMap.put(playerId, isClaimed);
            lastPlayerStatusMap.put(playerId, currentStatus);

            String message;
            if (isClaimed && newProfile != null) {
                String ownerName = newProfile.getColoredOwnerName();
                String claimName = newProfile.getColoredName();

                if (newProfile.isOwner(playerId)) {
                    message = configManager.getActionBarMessage("actionbar-owned-by-you")
                            .replace("<claim>", claimName)
                            .replace("<name>", claimName);
                } else {
                    String status = PermissionResolver.getPlayerStatus(newProfile, playerId);
                    if (status.equals("banned")) {
                        message = configManager.getActionBarMessage("actionbar-banned")
                                .replace("<owner>", ownerName)
                                .replace("<claim>", claimName)
                                .replace("<name>", claimName);
                    } else if (status.equals("member") || status.equals("trusted")) {
                        message = configManager.getActionBarMessage("actionbar-trusted")
                                .replace("<owner>", ownerName)
                                .replace("<claim>", claimName)
                                .replace("<name>", claimName);
                    } else if (player.hasPermission("landclaim.admin")) {
                        message = configManager.getActionBarMessage("actionbar-admin")
                                .replace("<owner>", ownerName)
                                .replace("<claim>", claimName)
                                .replace("<name>", claimName);
                    } else {
                        message = configManager.getActionBarMessage("actionbar-owned-by-other")
                                .replace("<owner>", ownerName)
                                .replace("<claim>", claimName)
                                .replace("<name>", claimName);
                    }
                }
            } else {
                message = configManager.getActionBarMessage("actionbar-wilderness");
            }

            lastActionBarMap.put(playerId, message);
            sendActionBar(player, message);
        } else if (configManager.isActionBarPersistent()) {
            // Re-send cached message each interval only when persistent mode is enabled.
            String cachedMessage = lastActionBarMap.get(playerId);
            if (cachedMessage != null) {
                sendActionBar(player, cachedMessage);
            }
        }
    }

    private void sendActionBar(Player player, String message) {
        if (!configManager.isActionBarEnabled()) {
            return;
        }
        player.sendActionBar(MiniMessage.miniMessage().deserialize(message));
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null)
            return;

        Chunk fromChunk = from.getChunk();
        Chunk toChunk = to.getChunk();
        if (fromChunk.equals(toChunk))
            return;

        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        // Ban enforcement: if the player is banned from the destination claim, push
        // them back to their previous position. Admins and active raid events bypass
        // claim bans so owners cannot lock raiders out with /claim ban.
        if (!player.hasPermission("landclaim.admin") && !configManager.isRaidEnabled()) {
            ClaimProfile toProfile = claimManager.getProfileAt(new ChunkPosition(toChunk));
            if (toProfile != null && toProfile.isBanned(playerId)) {
                event.setTo(from);
                return;
            }
        }

        // Instantly update action bar and titles on chunk crossing
        updateActionBar(player);

        if (plugin.getCommandHandler().isAutoClaimEnabled(playerId)) {
            ChunkPosition pos = new ChunkPosition(toChunk);
            if (!claimManager.isChunkClaimed(pos)) {
                if (claimManager.claimChunk(player, toChunk)) {
                    ClaimProfile profile = claimManager.getActiveProfile(player);
                    int count = profile != null ? profile.getOwnedChunks().size() : 1;
                    int limit = claimManager.getClaimLimit(player);
                    player.sendMessage(configManager.getMessage("chunk-claimed",
                            "<chunks>", String.valueOf(count),
                            "<limit>", String.valueOf(limit)));
                    plugin.getVisualizationManager().showTemporary(player);
                    player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.5f);
                }
            }
        }

        if (plugin.getCommandHandler().isAutoUnclaimEnabled(playerId)) {
            ChunkPosition toPos = new ChunkPosition(toChunk);
            ClaimProfile activeProfile = claimManager.getActiveProfile(player);
            if (activeProfile != null && activeProfile.getOwnedChunks().contains(toPos) && activeProfile.isOwner(playerId)) {
                if (!claimManager.isClaimLocked(player, activeProfile) && claimManager.unclaimChunk(toChunk, playerId,
                        org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent.DeleteReason.PLAYER_ABANDON)) {
                    int count = activeProfile.getOwnedChunks().size();
                    int limit = claimManager.getClaimLimit(player);
                    player.sendMessage(configManager.getMessage("chunk-unclaimed",
                            "<chunks>", String.valueOf(count),
                            "<limit>", String.valueOf(limit)));
                    plugin.getVisualizationManager().showTemporary(player);
                    player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.8f);
                }
            }
        }
    }

    public void cleanupPlayer(UUID playerId) {
        lastChunkMap.remove(playerId);
        lastActionBarMap.remove(playerId);
        lastClaimStatusMap.remove(playerId);
        lastPlayerStatusMap.remove(playerId);
        chatNotifyPreferences.remove(playerId);
    }

    public boolean isChatNotifyEnabled(UUID playerId) {
        return chatNotifyPreferences.getOrDefault(playerId, configManager.isClaimChatNotificationsEnabled());
    }

    public void setChatNotifyEnabled(UUID playerId, boolean enabled) {
        chatNotifyPreferences.put(playerId, enabled);
    }

    /**
     * Invalidate player's action bar cache so the next periodic tick recomputes.
     * Called by commands that change claim state (claim/unclaim).
     */
    public void updatePlayerClaimCache(Player player) {
        UUID playerId = player.getUniqueId();
        // Remove cached state to force full recomputation on next periodic tick
        lastChunkMap.remove(playerId);
        lastActionBarMap.remove(playerId);
        lastClaimStatusMap.remove(playerId);
        lastPlayerStatusMap.remove(playerId);

        if (plugin.getLocatorBarManager() != null && player.isOnline() && player.getWorld() != null) {
            org.ayosynk.landClaimPlugin.util.FoliaScheduler.runForPlayer(plugin, player, () -> {
                if (player.isOnline() && player.getWorld() != null) {
                    plugin.getLocatorBarManager().updatePlayer(
                            player,
                            claimManager.getProfileAt(new ChunkPosition(player.getLocation())));
                }
            });
        }
    }

    /**
     * Teleport a banned player out of a claim they are currently standing in.
     * Used by the ban flow when a player is banned while still inside the claim
     * (e.g. an owner bans a member who happens to be online). Looks at the four
     * adjacent chunks first; falls back to a small BFS if all are claimed.
     */
    public void ejectBannedPlayer(Player player, ClaimProfile bannedFrom) {
        if (player == null || !player.isOnline() || bannedFrom == null || configManager.isRaidEnabled()) return;

        FoliaScheduler.runForPlayer(plugin, player, () -> {
            ChunkPosition current = new ChunkPosition(player.getLocation().getChunk());

            // Already outside? Nothing to do.
            if (!bannedFrom.ownsChunk(current)) {
                return;
            }

            ChunkPosition safe = findNearbySafeChunk(current, bannedFrom);
            if (safe == null) {
                player.sendMessage(configManager.getMessage("banned-no-escape"));
                return;
            }

            final ChunkPosition target = safe;
            org.bukkit.World world = player.getWorld();
            int blockX = (target.x() << 4) + 8;
            int blockZ = (target.z() << 4) + 8;
            FoliaScheduler.runAtLocation(plugin,
                    new org.bukkit.Location(world, blockX + 0.5, 0, blockZ + 0.5), () -> {
                int blockY = world.getHighestBlockYAt(blockX, blockZ);
                org.bukkit.Location safeLoc = new org.bukkit.Location(world, blockX + 0.5, blockY + 1.0, blockZ + 0.5);
                player.teleportAsync(safeLoc).thenAccept(success -> {
                    if (success) {
                        player.sendMessage(configManager.getMessage("banned-teleported-out",
                                "<owner>", bannedFrom.getDisplayOwnerName()));
                    }
                });
            });
        });
    }

    private ChunkPosition findNearbySafeChunk(ChunkPosition start, ClaimProfile profile) {
        // BFS outward up to 16 chunks — well past any normal claim footprint.
        java.util.Set<ChunkPosition> visited = new java.util.HashSet<>();
        java.util.Queue<ChunkPosition> queue = new java.util.LinkedList<>();
        queue.add(start);
        visited.add(start);

        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int maxRadius = 16;

        while (!queue.isEmpty()) {
            ChunkPosition current = queue.poll();
            if (!profile.ownsChunk(current)) {
                return current;
            }
            if (Math.abs(current.x() - start.x()) > maxRadius
                    || Math.abs(current.z() - start.z()) > maxRadius) {
                continue;
            }
            for (int[] dir : dirs) {
                ChunkPosition neighbor = new ChunkPosition(current.world(), current.x() + dir[0], current.z() + dir[1]);
                if (visited.add(neighbor)) {
                    queue.add(neighbor);
                }
            }
        }
        return null;
    }
}
