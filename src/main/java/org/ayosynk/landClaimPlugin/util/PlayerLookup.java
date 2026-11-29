package org.ayosynk.landClaimPlugin.util;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.models.ClaimPlayer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Shared non-blocking player identity helpers backed by online players,
 * cached {@link ClaimPlayer} database records, and Paper's usercache lookup.
 */
public final class PlayerLookup {

    private PlayerLookup() {
    }

    /**
     * Resolve a display name for {@code playerId} without blocking on Mojang lookups.
     */
    public static String resolveName(UUID playerId) {
        if (playerId == null) {
            return "Unknown";
        }
        Player online = Bukkit.getPlayer(playerId);
        if (online != null) {
            return online.getName();
        }
        LandClaimPlugin plugin = LandClaimPlugin.getInstance();
        if (plugin != null && plugin.getCacheManager() != null) {
            ClaimPlayer cached = plugin.getCacheManager().getPlayerCache().getIfPresent(playerId);
            if (cached != null && cached.getLastKnownName() != null && !cached.getLastKnownName().isBlank()) {
                return cached.getLastKnownName();
            }
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(playerId);
        String name = offline != null ? offline.getName() : null;
        return (name != null && !name.isBlank()) ? name : playerId.toString();
    }

    /**
     * Resolve a player UUID from an online player or Paper's local usercache without
     * firing synchronous web lookups.
     */
    public static UUID resolveCachedUuid(String playerName) {
        if (playerName == null || playerName.isBlank()) {
            return null;
        }
        Player online = Bukkit.getPlayerExact(playerName);
        if (online != null) {
            return online.getUniqueId();
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(playerName);
        return cached != null ? cached.getUniqueId() : null;
    }

    /**
     * Record a player's latest name and seen timestamp in the player cache and SQL storage.
     */
    public static void updateKnownIdentity(LandClaimPlugin plugin, Player player) {
        if (plugin == null || player == null) {
            return;
        }
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        ClaimPlayer cp = plugin.getCacheManager().getPlayerCache().getIfPresent(id);
        if (cp != null) {
            cp.setLastKnownName(player.getName());
            cp.setLastSeenAt(now);
            plugin.getDatabaseManager().getPlayerDao().savePlayer(cp);
        }
    }
}
