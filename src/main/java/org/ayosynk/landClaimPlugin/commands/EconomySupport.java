package org.ayosynk.landClaimPlugin.commands;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.api.economy.EconomyBridge;
import org.bukkit.Bukkit;

/**
 * Resolves {@link EconomyBridge} directly from Bukkit's {@code ServicesManager}.
 */
final class EconomySupport {

    private EconomySupport() {
    }

    static EconomyBridge resolve(LandClaimPlugin plugin) {
        return Bukkit.getServicesManager().load(EconomyBridge.class);
    }
}
