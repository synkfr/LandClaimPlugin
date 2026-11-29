package org.ayosynk.landClaimPlugin.managers;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.config.PluginConfig;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.util.FoliaScheduler;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Integrates claims with the native Minecraft/Paper Player Locator Bar.
 * <ul>
 *     <li>When {@link ClaimProfile#isHideFromLocatorBar()} is enabled, players standing
 *         inside the claim receive a transient {@code -1.0} {@link AttributeModifier}
 *         on {@link Attribute#WAYPOINT_TRANSMIT_RANGE}, hiding their dot cleanly.</li>
 *     <li>When visible and {@code locator-bar.color-tinting} is enabled on Paper 1.21.11+,
 *         a player's waypoint adopts the claim's configured hex color via
 *         {@code LivingEntity#setWaypointColor}.</li>
 * </ul>
 */
public class LocatorBarManager {

    private static final NamespacedKey STEALTH_MODIFIER_KEY = new NamespacedKey("landclaim", "locator_stealth");
    private static final AttributeModifier STEALTH_MODIFIER = new AttributeModifier(
            STEALTH_MODIFIER_KEY, -1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
    private static final MethodHandle SET_WAYPOINT_COLOR = resolveSetWaypointColor();

    private static final Map<String, Color> COLOR_CACHE = new ConcurrentHashMap<>();

    private final LandClaimPlugin plugin;

    public LocatorBarManager(LandClaimPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Synchronizes a player's Locator Bar stealth modifier and waypoint tint with
     * the claim at their current position. Must run on the player's owning region thread.
     */
    public void updatePlayer(Player player, ClaimProfile profileAtLoc) {
        if (player == null || !player.isOnline()) {
            return;
        }
        PluginConfig.LocatorBarConfig config = plugin.getConfigManager().getPluginConfig().locatorBar;
        if (!config.enabled) {
            clearPlayer(player);
            return;
        }

        boolean hide = profileAtLoc != null && profileAtLoc.isHideFromLocatorBar();
        setStealth(player, hide);

        if (!hide && config.colorTinting && profileAtLoc != null && profileAtLoc.getClaimColor() != null) {
            Color color = parseBukkitColor(profileAtLoc.getClaimColor());
            setWaypointColorSafe(player, color);
        } else {
            setWaypointColorSafe(player, null);
        }
    }

    /**
     * Re-evaluates all online players currently standing inside the given claim profile.
     */
    public void refreshClaim(ClaimProfile profile) {
        if (profile == null) {
            return;
        }
        UUID profileId = profile.getProfileId();
        for (Player online : Bukkit.getOnlinePlayers()) {
            FoliaScheduler.runForPlayer(plugin, online, () -> {
                if (!online.isOnline() || online.getWorld() == null) {
                    return;
                }
                ChunkPosition pos = new ChunkPosition(online.getLocation());
                ClaimProfile atLoc = plugin.getClaimManager().getProfileAt(pos);
                if (atLoc != null && atLoc.getProfileId().equals(profileId)) {
                    updatePlayer(online, atLoc);
                } else {
                    updatePlayer(online, atLoc);
                }
            });
        }
    }

    /**
     * Removes any transient Locator Bar stealth modifier and custom waypoint tint.
     */
    public void clearPlayer(Player player) {
        if (player == null) {
            return;
        }
        setStealth(player, false);
        setWaypointColorSafe(player, null);
    }

    private static MethodHandle resolveSetWaypointColor() {
        try {
            return MethodHandles.publicLookup().findVirtual(
                    LivingEntity.class,
                    "setWaypointColor",
                    MethodType.methodType(void.class, Color.class));
        } catch (Throwable ignored) {
            // Available on Paper 1.21.11+; stealth attribute still works on 1.21.7-1.21.10.
            return null;
        }
    }

    private static void setWaypointColorSafe(Player player, Color color) {
        if (SET_WAYPOINT_COLOR == null) {
            return;
        }
        try {
            SET_WAYPOINT_COLOR.invokeExact((LivingEntity) player, color);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Clears transient modifiers from all online players during plugin shutdown.
     */
    public void shutdown() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            clearPlayer(online);
        }
    }

    private static void setStealth(Player player, boolean hide) {
        AttributeInstance attr = player.getAttribute(Attribute.WAYPOINT_TRANSMIT_RANGE);
        if (attr == null) {
            return;
        }
        boolean hasModifier = attr.getModifier(STEALTH_MODIFIER_KEY) != null;
        if (hide && !hasModifier) {
            attr.addTransientModifier(STEALTH_MODIFIER);
        } else if (!hide && hasModifier) {
            attr.removeModifier(STEALTH_MODIFIER_KEY);
        }
    }

    private static Color parseBukkitColor(String hex) {
        if (hex == null || hex.isBlank()) {
            return null;
        }
        return COLOR_CACHE.computeIfAbsent(hex.toUpperCase(), k -> {
            try {
                String clean = k.startsWith("#") ? k.substring(1) : k;
                if (clean.length() != 6) {
                    return null;
                }
                int rgb = Integer.parseInt(clean, 16);
                return Color.fromRGB(rgb);
            } catch (NumberFormatException ignored) {
                return null;
            }
        });
    }
}
