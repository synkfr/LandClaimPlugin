package org.ayosynk.landClaimPlugin.listeners.protections;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.CombatManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;

import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;

public class PvpProtectionListener implements Listener {

    private final LandClaimPlugin plugin;
    private final ClaimManager claimManager;
    private final ConfigManager configManager;

    public PvpProtectionListener(LandClaimPlugin plugin, ClaimManager claimManager,
            ConfigManager configManager) {
        this.plugin = plugin;
        this.claimManager = claimManager;
        this.configManager = configManager;
    }

    private boolean isPvpAllowed(Location location) {
        // Force-enabled via config: PvP is always allowed regardless of per-claim
        // pvpEnabled. The /claim pvp command also refuses to toggle when this is set.
        if (configManager.getPluginConfig().pvp.forceEnabled) {
            return true;
        }
        ChunkPosition pos = new ChunkPosition(location);
        org.ayosynk.landClaimPlugin.models.ClaimProfile profile = claimManager.getProfileAt(pos);
        // Raid PvP covers player claims only; admin claims (spawn) keep their own setting.
        if (configManager.isRaidForcePvp() && (profile == null || !profile.isAdminClaim())) {
            return true;
        }
        if (profile != null) {
            // Check if PvP is enabled and timer hasn't expired
            if (profile.isPvpEnabled()) {
                if (profile.getPvpTimerEnd() == 0 || System.currentTimeMillis() <= profile.getPvpTimerEnd()) {
                    return true;
                } else {
                    // Timer expired, PvP should be false
                    profile.setPvpEnabled(false);
                    profile.setPvpTimerEnd(0);
                    // We don't save async here to avoid spamming the DB, it will be saved next time they modify something or periodically.
                    // Or we could run an async save here, but let's just return false.
                    return false;
                }
            }
            return false;
        }
        // Check wilderness protection for PvP!
        org.bukkit.World world = org.bukkit.Bukkit.getWorld(pos.world());
        if (world != null && (org.ayosynk.landClaimPlugin.managers.WildernessProtection.isDenied(world, null, "PVP")
                || org.ayosynk.landClaimPlugin.managers.WildernessProtection.isDenied(world, null, "DAMAGE_PLAYERS"))) {
            return false;
        }
        return true; // PvP is allowed in wilderness
    }

    private boolean isPvpInteractionAllowed(Player attacker, Player victim) {
        boolean bypassInCombat = configManager.getPluginConfig().pvp.combatTagBypass;
        CombatManager combatManager = plugin.getCombatManager();

        boolean victimAllowed = isPvpAllowed(victim.getLocation())
                || (bypassInCombat && combatManager.isInCombat(victim));
        if (!victimAllowed) {
            return false;
        }

        return isPvpAllowed(attacker.getLocation())
                || (bypassInCombat && (combatManager.isInCombat(attacker) || combatManager.isInCombat(victim)));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player))
            return;

        Player victim = (Player) event.getEntity();
        Player attacker = null;

        if (event.getDamager() instanceof Player) {
            attacker = (Player) event.getDamager();
        } else if (event.getDamager() instanceof Projectile projectile) {
            if (projectile.getShooter() instanceof Player) {
                attacker = (Player) projectile.getShooter();
            }
        } else if (event.getDamager() instanceof org.bukkit.entity.AreaEffectCloud cloud) {
            if (cloud.getSource() instanceof Player) {
                attacker = (Player) cloud.getSource();
            }
        } else if (event.getDamager() instanceof org.bukkit.entity.TNTPrimed tnt) {
            if (tnt.getSource() instanceof Player) {
                attacker = (Player) tnt.getSource();
            }
        }

        if (attacker == null || attacker.equals(victim))
            return;

        if (!isPvpInteractionAllowed(attacker, victim)) {
            event.setCancelled(true);
            attacker.sendMessage(configManager.getMessage("pvp-denied"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPotionSplash(PotionSplashEvent event) {
        ThrownPotion potion = event.getPotion();
        if (!(potion.getShooter() instanceof Player))
            return;

        Player thrower = (Player) potion.getShooter();

        // Check each affected entity
        event.getAffectedEntities().forEach(entity -> {
            if (entity instanceof Player victim && !victim.equals(thrower)) {
                // If the victim is in a claim where PvP is disabled, or thrower is in claim
                if (!isPvpInteractionAllowed(thrower, victim)) {
                    event.setIntensity(entity, 0); // Nullify effect on this specific player
                }
            }
        });
    }
}
