package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.util.FoliaScheduler;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashSet;
import java.util.LinkedList;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles: /claim unstuck.
 */
public class UnstuckCommand implements LandClaimCommand {

    private static final Map<UUID, Long> COOLDOWNS = new ConcurrentHashMap<>();

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        claimRoot.then(Commands.literal("unstuck")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.unstuck", this::handleUnstuck)));
    }

    private void handleUnstuck(LandClaimPlugin plugin, Player player) {
        ConfigManager configManager = plugin.getConfigManager();
        int cooldownSeconds = configManager.getUnstuckCooldown();
        if (cooldownSeconds > 0 && !player.hasPermission("landclaim.admin")) {
            Long lastUse = COOLDOWNS.get(player.getUniqueId());
            if (lastUse != null) {
                long elapsedSeconds = (System.currentTimeMillis() - lastUse) / 1000L;
                if (elapsedSeconds < cooldownSeconds) {
                    long remaining = cooldownSeconds - elapsedSeconds;
                    player.sendMessage(configManager.getMessage("protection.unstuck-cooldown",
                            "<seconds>", String.valueOf(remaining)));
                    return;
                }
            }
        }
        ChunkPosition startPos = new ChunkPosition(player.getLocation().getChunk());
        FoliaScheduler.runAsync(plugin, () -> unstuckPlayer(plugin, player, startPos));
    }

    private void unstuckPlayer(LandClaimPlugin plugin, Player player, ChunkPosition startPos) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager configManager = plugin.getConfigManager();
        if (!claimManager.isChunkClaimed(startPos)) {
            player.sendMessage(configManager.getMessage("unstuck-not-in-claim"));
            return;
        }
        if (configManager.getUnstuckCooldown() > 0) {
            COOLDOWNS.put(player.getUniqueId(), System.currentTimeMillis());
        }
        player.sendMessage(configManager.getMessage("unstuck-searching"));

        Queue<ChunkPosition> queue = new LinkedList<>();
        Set<ChunkPosition> visited = new HashSet<>();
        queue.add(startPos);
        visited.add(startPos);

        int maxRadiusChunks = 50;
        ChunkPosition safeChunk = null;
        int[][] dirs = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };

        while (!queue.isEmpty()) {
            ChunkPosition current = queue.poll();
            if (!claimManager.isChunkClaimed(current)) {
                safeChunk = current;
                break;
            }
            if (Math.abs(current.x() - startPos.x()) > maxRadiusChunks
                    || Math.abs(current.z() - startPos.z()) > maxRadiusChunks) {
                continue;
            }
            for (int[] dir : dirs) {
                ChunkPosition neighbor = new ChunkPosition(current.world(), current.x() + dir[0], current.z() + dir[1]);
                if (visited.add(neighbor)) {
                    queue.add(neighbor);
                }
            }
        }

        if (safeChunk == null) {
            player.sendMessage(configManager.getMessage("unstuck-failed"));
            return;
        }

        World world = Bukkit.getWorld(safeChunk.world());
        if (world == null) {
            player.sendMessage(configManager.getMessage("unstuck-failed"));
            return;
        }
        int blockX = (safeChunk.x() << 4) + 8;
        int blockZ = (safeChunk.z() << 4) + 8;
        world.getChunkAtAsync(safeChunk.x(), safeChunk.z()).thenAccept(chunk -> {
            Location probe = new Location(world, blockX + 0.5, 0, blockZ + 0.5);
            FoliaScheduler.runAtLocation(plugin, probe, () -> {
                int blockY = world.getHighestBlockYAt(blockX, blockZ);
                Location safeLoc = new Location(world, blockX + 0.5, blockY + 1.0, blockZ + 0.5);
                player.teleportAsync(safeLoc, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(success -> {
                    if (success) {
                        player.sendMessage(configManager.getMessage("unstuck-success"));
                    } else {
                        player.sendMessage(configManager.getMessage("unstuck-failed"));
                    }
                });
            });
        });
    }
}
