package org.ayosynk.landClaimPlugin.listeners.protections;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.config.PluginConfig;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.managers.PermissionResolver;
import org.ayosynk.landClaimPlugin.managers.WildernessProtection;

import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockFromToEvent;
import io.papermc.paper.event.player.PlayerOpenSignEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;

public class BlockProtectionListener implements Listener {

    private final ClaimManager claimManager;
    private final ConfigManager configManager;

    public BlockProtectionListener(LandClaimPlugin plugin, ClaimManager claimManager,
            ConfigManager configManager) {
        this.claimManager = claimManager;
        this.configManager = configManager;
    }

    private boolean checkPermission(Player player, Block block, org.bukkit.event.Cancellable event, String permission) {
        if (player.hasPermission("landclaim.admin"))
            return true;

        ChunkPosition pos = new ChunkPosition(block);
        ClaimProfile profile = claimManager.getProfileAt(pos);
        if (profile != null) {
            if (PermissionResolver.hasPermission(profile, player.getUniqueId(), permission)) {
                return true;
            }

            event.setCancelled(true);
            player.sendMessage(configManager.getMessage("access-denied"));
            return false;
        }

        // No claim at this chunk — fall through to wilderness protection.
        if (WildernessProtection.isDenied(block.getWorld(), player, permission)) {
            event.setCancelled(true);
            player.sendMessage(configManager.getMessage("wilderness-protected"));
            return false;
        }

        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        checkPermission(event.getPlayer(), event.getBlock(), event, "BLOCK_BREAK");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        checkPermission(event.getPlayer(), event.getBlock(), event, "BLOCK_PLACE");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        if (event.getPlayer() == null) {
            // Fire spreading (or lava lighting) in from outside the claim.
            Block from = event.getIgnitingBlock();
            if (from != null && isCrossBorderBlocked(from, event.getBlock(), false)) {
                event.setCancelled(true);
            }
            return;
        }
        checkPermission(event.getPlayer(), event.getBlock(), event, "BLOCK_IGNITE");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBurn(org.bukkit.event.block.BlockBurnEvent event) {
        Block from = event.getIgnitingBlock();
        if (from != null && isCrossBorderBlocked(from, event.getBlock(), false)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        Block block = event.getBlockClicked().getRelative(event.getBlockFace());
        if (!checkPermission(event.getPlayer(), block, event, "USE_BUCKETS")) {
            event.getPlayer().sendMessage(configManager.getMessage("bucket-denied"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        Block block = event.getBlockClicked();
        if (!checkPermission(event.getPlayer(), block, event, "USE_BUCKETS")) {
            event.getPlayer().sendMessage(configManager.getMessage("bucket-denied"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        checkPermission(event.getPlayer(), event.getBlock(), event, "MODIFY_SIGNS");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerOpenSign(PlayerOpenSignEvent event) {
        checkPermission(event.getPlayer(), event.getSign().getBlock(), event, "MODIFY_SIGNS");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerInteractForFertilizer(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || event.getItem() == null)
            return;

        if (event.getItem().getType() == Material.BONE_MEAL) {
            checkPermission(event.getPlayer(), event.getClickedBlock(), event, "USE_FERTILIZER");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFluidFlow(BlockFromToEvent event) {
        Block source = event.getBlock();
        if (!source.isLiquid()) {
            return;
        }
        PluginConfig cfg = configManager.getPluginConfig();
        if (cfg == null || !cfg.protection.preventCrossBorderFluidFlow) {
            return;
        }
        if (isCrossBorderBlocked(source, event.getToBlock(), true)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDispense(BlockDispenseEvent event) {
        PluginConfig cfg = configManager.getPluginConfig();
        if (cfg == null || !cfg.protection.preventCrossBorderDispensers) {
            return;
        }
        Block source = event.getBlock();
        if (!(source.getBlockData() instanceof Directional directional)) {
            return;
        }
        if (isCrossBorderBlocked(source, source.getRelative(directional.getFacing()), false)) {
            event.setCancelled(true);
        }
    }

    private boolean isCrossBorderBlocked(Block source, Block target, boolean checkClaimFluidToggle) {
        int sourceCx = source.getX() >> 4;
        int sourceCz = source.getZ() >> 4;
        int targetCx = target.getX() >> 4;
        int targetCz = target.getZ() >> 4;
        String targetWorld = target.getWorld().getName();
        String sourceWorld = source.getWorld().getName();

        // Fast bit-shift check avoids chunk lookups when flow stays in the same chunk.
        if (sourceCx == targetCx && sourceCz == targetCz && sourceWorld.equals(targetWorld)) {
            return false;
        }
        ClaimProfile targetProfile = claimManager.getProfileAt(new ChunkPosition(targetWorld, targetCx, targetCz));
        if (targetProfile == null) {
            return false;
        }
        if (checkClaimFluidToggle && targetProfile.isFluidFlowEnabled()) {
            return false;
        }
        ClaimProfile sourceProfile = claimManager.getProfileAt(new ChunkPosition(sourceWorld, sourceCx, sourceCz));
        return sourceProfile == null || !sourceProfile.getProfileId().equals(targetProfile.getProfileId());
    }
}
