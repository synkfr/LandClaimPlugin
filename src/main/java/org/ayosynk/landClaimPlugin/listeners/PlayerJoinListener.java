package org.ayosynk.landClaimPlugin.listeners;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.managers.LocatorBarManager;
import org.ayosynk.landClaimPlugin.managers.VisualizationManager;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimPlayer;
import org.ayosynk.landClaimPlugin.util.FoliaScheduler;
import org.ayosynk.landClaimPlugin.util.PlayerLookup;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

public class PlayerJoinListener implements Listener {
    private final LandClaimPlugin plugin;
    private final VisualizationManager visualizationManager;

    public PlayerJoinListener(LandClaimPlugin plugin, VisualizationManager visualizationManager) {
        this.plugin = plugin;
        this.visualizationManager = visualizationManager;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerLookup.updateKnownIdentity(plugin, player);
        visualizationManager.handlePlayerJoin(player);

        long now = System.currentTimeMillis();
        plugin.getDatabaseManager().getPlayerDao().getPlayer(player.getUniqueId())
                .thenAccept(claimPlayer -> {
                    claimPlayer.setLastKnownName(player.getName());
                    claimPlayer.setLastSeenAt(now);
                    plugin.getCacheManager().getPlayerCache().put(player.getUniqueId(), claimPlayer);
                    plugin.getDatabaseManager().getPlayerDao().savePlayer(claimPlayer);
                });

        FoliaScheduler.runForPlayer(plugin, player, () -> {
            if (!player.isOnline() || player.getWorld() == null) {
                return;
            }
            LocatorBarManager locatorBar = plugin.getLocatorBarManager();
            if (locatorBar != null) {
                locatorBar.updatePlayer(player,
                        plugin.getClaimManager().getProfileAt(new ChunkPosition(player.getLocation())));
            }
        });

        if (plugin.getUpdateManager() != null) {
            FoliaScheduler.runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    plugin.getUpdateManager().notifyPlayerIfUpdateAvailable(player);
                }
            }, 40L);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        ClaimPlayer cached = plugin.getCacheManager().getPlayerCache().getIfPresent(playerId);
        if (cached != null) {
            cached.setLastKnownName(player.getName());
            cached.setLastSeenAt(System.currentTimeMillis());
            plugin.getDatabaseManager().getPlayerDao().savePlayer(cached);
        }

        LocatorBarManager locatorBar = plugin.getLocatorBarManager();
        if (locatorBar != null) {
            locatorBar.clearPlayer(player);
        }

        visualizationManager.handlePlayerQuit(playerId);
        plugin.getCommandHandler().cleanupPlayer(playerId);
        plugin.getListenerManager().getEventListener().cleanupPlayer(playerId);
    }
}