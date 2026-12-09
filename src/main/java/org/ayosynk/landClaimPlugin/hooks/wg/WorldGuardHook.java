package org.ayosynk.landClaimPlugin.hooks.wg;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.bukkit.Bukkit;
import org.bukkit.World;

public class WorldGuardHook {

    public static StateFlag ALLOW_LAND_CLAIMS_FLAG;
    private static boolean registered = false;

    /**
     * Must be called during plugin's onLoad phase!
     */
    public static void onLoad() {
        try {
            FlagRegistry registry = WorldGuard.getInstance().getFlagRegistry();
            StateFlag flag = new StateFlag("allow-land-claims", false); // Deny by default if set, null if not set
            registry.register(flag);
            ALLOW_LAND_CLAIMS_FLAG = flag;
            registered = true;
        } catch (com.sk89q.worldguard.protection.flags.registry.FlagConflictException e) {
            FlagRegistry registry = WorldGuard.getInstance().getFlagRegistry();
            com.sk89q.worldguard.protection.flags.Flag<?> existing = registry.get("allow-land-claims");
            if (existing instanceof StateFlag) {
                ALLOW_LAND_CLAIMS_FLAG = (StateFlag) existing;
                registered = true;
            }
        } catch (Exception ignored) {
        }
    }

    public static boolean isRegistered() {
        return registered;
    }

    public static boolean isTooCloseToWorldGuardRegion(ChunkPosition pos, int gap) {
        if (!registered) return false;

        World world = Bukkit.getWorld(pos.world());
        if (world == null) return false;

        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager regionManager = container.get(BukkitAdapter.adapt(world));
            if (regionManager == null) return false;

            int chunkX = pos.x();
            int chunkZ = pos.z();

            // Evaluate effective WorldGuard flag (respects __global__ DENY + higher-priority ALLOW zones).
            ApplicableRegionSet targetRegions = regionManager.getApplicableRegions(chunkRegion(world, chunkX, chunkZ));
            StateFlag.State effective = ALLOW_LAND_CLAIMS_FLAG != null
                    ? targetRegions.queryState(null, ALLOW_LAND_CLAIMS_FLAG)
                    : null;
            if (effective == StateFlag.State.DENY) {
                return true;
            }
            if (gap <= 0) {
                return false;
            }

            for (int dx = -gap; dx <= gap; dx++) {
                for (int dz = -gap; dz <= gap; dz++) {
                    ApplicableRegionSet regions = regionManager.getApplicableRegions(chunkRegion(world, chunkX + dx, chunkZ + dz));
                    for (ProtectedRegion region : regions) {
                        if ("__global__".equals(region.getId())) {
                            continue;
                        }
                        StateFlag.State flagState = ALLOW_LAND_CLAIMS_FLAG != null
                                ? region.getFlag(ALLOW_LAND_CLAIMS_FLAG)
                                : null;
                        if (flagState != StateFlag.State.ALLOW) {
                            return true; // Overlaps or within gap of a region without ALLOW
                        }
                    }
                }
            }
        } catch (Exception e) {
            Bukkit.getLogger().warning("Error checking WorldGuard regions: " + e.getMessage());
        }
        return false;
    }

    private static ProtectedCuboidRegion chunkRegion(World world, int chunkX, int chunkZ) {
        int blockX = chunkX << 4;
        int blockZ = chunkZ << 4;
        BlockVector3 min = BlockVector3.at(blockX, world.getMinHeight(), blockZ);
        BlockVector3 max = BlockVector3.at(blockX + 15, world.getMaxHeight(), blockZ + 15);
        return new ProtectedCuboidRegion("temp-claim-check", min, max);
    }
}
