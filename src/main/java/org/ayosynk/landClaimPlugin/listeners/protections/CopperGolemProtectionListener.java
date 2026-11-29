package org.ayosynk.landClaimPlugin.listeners.protections;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;

/**
 * Runtime-guarded protection for Copper Golems (Minecraft 1.21.9+).
 * <p>
 * Hooks Paper's {@code ItemTransportingEntityValidateTargetEvent} dynamically via
 * {@link MethodHandle} so the plugin compiles cleanly against Paper 1.21.6+ while
 * preventing golems outside a claim (or inside another claim) from accessing protected containers.
 */
public final class CopperGolemProtectionListener {

    private static final String EVENT_FQN = "io.papermc.paper.event.entity.ItemTransportingEntityValidateTargetEvent";

    private CopperGolemProtectionListener() {
    }

    public static boolean registerIfSupported(LandClaimPlugin plugin, ClaimManager claimManager) {
        try {
            Class<?> rawClass = Class.forName(EVENT_FQN);
            if (!Event.class.isAssignableFrom(rawClass)) {
                return false;
            }
            Class<? extends Event> eventClass = rawClass.asSubclass(Event.class);

            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Method getEntityM = rawClass.getMethod("getEntity");
            Method getBlockM = rawClass.getMethod("getBlock");
            Method setAllowedM = rawClass.getMethod("setAllowed", boolean.class);

            MethodHandle getEntity = lookup.unreflect(getEntityM);
            MethodHandle getBlock = lookup.unreflect(getBlockM);
            MethodHandle setAllowed = lookup.unreflect(setAllowedM);

            Listener marker = new Listener() {
            };
            Bukkit.getPluginManager().registerEvent(eventClass, marker, EventPriority.HIGHEST, (listener, event) -> {
                if (!eventClass.isInstance(event)) {
                    return;
                }
                try {
                    Block block = (Block) getBlock.invoke(event);
                    Entity entity = (Entity) getEntity.invoke(event);
                    if (block == null || entity == null) {
                        return;
                    }
                    ClaimProfile targetProfile = claimManager.getProfileAt(new ChunkPosition(block.getLocation()));
                    if (targetProfile == null) {
                        return;
                    }
                    ClaimProfile entityProfile = claimManager.getProfileAt(new ChunkPosition(entity.getLocation()));
                    if (entityProfile == null || !entityProfile.getProfileId().equals(targetProfile.getProfileId())) {
                        setAllowed.invoke(event, false);
                    }
                } catch (Throwable ignored) {
                }
            }, plugin, true);
            return true;
        } catch (ClassNotFoundException ignored) {
            // Running on Paper/Folia 1.21.6–1.21.8 without ItemTransportingEntityValidateTargetEvent.
            return false;
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not hook Copper Golem protection: " + t.getMessage());
            return false;
        }
    }
}
