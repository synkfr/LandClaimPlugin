package org.ayosynk.landClaimPlugin.managers;

import org.ayosynk.landClaimPlugin.models.BlockPermission;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.inventory.InventoryHolder;

/**
 * Resolves a Minecraft Block into a specific BlockPermission for claim protection.
 * Uses zero-snapshot {@code getState(false)} checks and runtime tag probes for 1.21.9+ blocks.
 */
public class BlockPermissionResolver {

    private static final Tag<Material> TAG_WOODEN_SHELVES = Bukkit.getTag(
            Tag.REGISTRY_BLOCKS, NamespacedKey.minecraft("wooden_shelves"), Material.class);
    private static final Tag<Material> TAG_COPPER_CHESTS = Bukkit.getTag(
            Tag.REGISTRY_BLOCKS, NamespacedKey.minecraft("copper_chests"), Material.class);
    private static final Tag<Material> TAG_COPPER_GOLEM_STATUES = Bukkit.getTag(
            Tag.REGISTRY_BLOCKS, NamespacedKey.minecraft("copper_golem_statues"), Material.class);

    /**
     * Resolves a block interaction into its required permission node.
     *
     * @return the required BlockPermission, or null if freely interactable.
     */
    public static BlockPermission resolve(Block block) {
        if (block == null)
            return null;
        Material type = block.getType();

        // 1. Specific explicit overrides
        if (type == Material.LECTERN)
            return BlockPermission.LECTERNS;
        if (type == Material.BELL)
            return BlockPermission.BELLS;

        // 2. Runtime-optional 1.21.9+ storage & copper statue blocks + 1.21.x storage blocks
        if ((TAG_WOODEN_SHELVES != null && TAG_WOODEN_SHELVES.isTagged(type))
                || (TAG_COPPER_CHESTS != null && TAG_COPPER_CHESTS.isTagged(type))
                || type == Material.DECORATED_POT
                || type == Material.CHISELED_BOOKSHELF
                || type == Material.CRAFTER
                || type == Material.VAULT) {
            return BlockPermission.CONTAINERS;
        }
        if (TAG_COPPER_GOLEM_STATUES != null && TAG_COPPER_GOLEM_STATUES.isTagged(type)) {
            return BlockPermission.WORKSTATIONS;
        }

        // 3. Containers without full block-entity NBT snapshot (1.21.6+)
        // Must come AFTER Lectern since Lectern implements InventoryHolder but has its own permission.
        if (block.getState(false) instanceof InventoryHolder) {
            return BlockPermission.CONTAINERS;
        }

        // 4. Tag-based matching
        if (Tag.DOORS.isTagged(type))
            return BlockPermission.DOORS;
        if (Tag.TRAPDOORS.isTagged(type))
            return BlockPermission.TRAPDOORS;
        if (Tag.FENCE_GATES.isTagged(type))
            return BlockPermission.FENCE_GATES;
        if (Tag.BEDS.isTagged(type))
            return BlockPermission.BEDS;

        if (Tag.BUTTONS.isTagged(type)
                || Tag.PRESSURE_PLATES.isTagged(type)
                || type == Material.LEVER
                || type == Material.TRIPWIRE_HOOK
                || type == Material.DAYLIGHT_DETECTOR) {
            return BlockPermission.REDSTONE;
        }

        // 5. Workstations & interactive blocks
        switch (type) {
            case ANVIL:
            case CHIPPED_ANVIL:
            case DAMAGED_ANVIL:
            case GRINDSTONE:
            case SMITHING_TABLE:
            case LOOM:
            case CARTOGRAPHY_TABLE:
            case FLETCHING_TABLE:
            case STONECUTTER:
            case COMPOSTER:
            case CRAFTING_TABLE:
            case ENCHANTING_TABLE:
            case DRAGON_EGG:
            case BEACON:
            case JUKEBOX:
            case RESPAWN_ANCHOR:
            case LODESTONE:
            case TRIAL_SPAWNER:
            case CREAKING_HEART:
                return BlockPermission.WORKSTATIONS;
            default:
                return null;
        }
    }
}
