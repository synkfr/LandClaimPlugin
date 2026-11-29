package org.ayosynk.landClaimPlugin.commands;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.api.economy.EconomyBridge;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * Resolves {@link EconomyBridge} via Bukkit's {@code ServicesManager}, with a
 * compatibility fallback to legacy {@code LandClaimPlugin-Economy} 3.4.0 reflection.
 */
final class EconomySupport {

    private EconomySupport() {
    }

    static EconomyBridge resolve(LandClaimPlugin plugin) {
        EconomyBridge registered = Bukkit.getServicesManager().load(EconomyBridge.class);
        if (registered != null) {
            return registered;
        }
        Plugin ecoPlugin = Bukkit.getPluginManager().getPlugin("LandClaimPlugin-Economy");
        if (ecoPlugin == null || !ecoPlugin.isEnabled()) {
            return null;
        }
        return new LegacyEconomyBridge(plugin, ecoPlugin);
    }

    private static final class LegacyEconomyBridge implements EconomyBridge {
        private final LandClaimPlugin plugin;
        private final Plugin ecoPlugin;

        private LegacyEconomyBridge(LandClaimPlugin plugin, Plugin ecoPlugin) {
            this.plugin = plugin;
            this.ecoPlugin = ecoPlugin;
        }

        @Override
        public boolean isLimitPurchasesEnabled() {
            try {
                Object config = ecoPlugin.getClass().getMethod("getEconomyConfig").invoke(ecoPlugin);
                Object limitPurchases = config.getClass().getField("limitPurchases").get(config);
                return (boolean) limitPurchases.getClass().getField("enabled").get(limitPurchases);
            } catch (Exception e) {
                return false;
            }
        }

        @Override
        public double getClaimBlockCost() {
            return getCost("claimBlockCost", 50.0);
        }

        @Override
        public double getRoleSlotCost() {
            return getCost("roleSlotCost", 150.0);
        }

        @Override
        public double getMemberSlotCost() {
            return getCost("memberSlotCost", 50.0);
        }

        @Override
        public double getWarpSlotCost() {
            return getCost("warpSlotCost", 75.0);
        }

        private double getCost(String fieldName, double defaultValue) {
            try {
                Object config = ecoPlugin.getClass().getMethod("getEconomyConfig").invoke(ecoPlugin);
                return (double) config.getClass().getField(fieldName).get(config);
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to resolve economy cost setting " + fieldName + ": " + e.getMessage());
                return defaultValue;
            }
        }

        @Override
        public String format(double amount) {
            try {
                Class<?> hook = Class.forName("org.ayosynk.landclaimeconomy.util.EconomyHook");
                return (String) hook.getMethod("format", double.class).invoke(null, amount);
            } catch (Exception e) {
                return String.format("%.2f", amount);
            }
        }

        @Override
        public double getBalance(Player player) {
            try {
                Class<?> hook = Class.forName("org.ayosynk.landclaimeconomy.util.EconomyHook");
                return (double) hook.getMethod("getBalance", OfflinePlayer.class).invoke(null, player);
            } catch (Exception e) {
                return 0.0;
            }
        }

        @Override
        public boolean chargePlayer(Player player, double cost, String actionType) {
            var cm = plugin.getConfigManager();
            try {
                Class<?> hook = Class.forName("org.ayosynk.landclaimeconomy.util.EconomyHook");
                double balance = (double) hook.getMethod("getBalance", OfflinePlayer.class).invoke(null, player);
                if (balance < cost) {
                    String costStr = (String) hook.getMethod("format", double.class).invoke(null, cost);
                    String balStr = (String) hook.getMethod("format", double.class).invoke(null, balance);
                    player.sendMessage(cm.getMessage("economy.insufficient-funds",
                            "<cost>", costStr, "<balance>", balStr));
                    return false;
                }
                boolean success = (boolean) hook.getMethod("withdraw", OfflinePlayer.class, double.class)
                        .invoke(null, player, cost);
                if (!success) {
                    player.sendMessage(cm.getMessage("economy.transaction-failed"));
                    return false;
                }
                Object database = ecoPlugin.getClass().getMethod("getDatabase").invoke(ecoPlugin);
                Method logMethod = database.getClass().getMethod(
                        "logTransaction", String.class, String.class, String.class, double.class, String.class);
                logMethod.invoke(database, player.getUniqueId().toString(), null, actionType, cost, null);
                return true;
            } catch (Exception e) {
                plugin.getLogger().severe("Error charging player: " + e.getMessage());
                player.sendMessage(cm.getMessage("economy.purchase-error"));
                return false;
            }
        }

        @Override
        public boolean listProfileForSale(Player seller, ClaimProfile profile, double price) {
            try {
                Object marketManager = ecoPlugin.getClass().getMethod("getMarketManager").invoke(ecoPlugin);
                Method listMethod = marketManager.getClass().getMethod(
                        "list", Player.class, ClaimProfile.class, double.class);
                listMethod.invoke(marketManager, seller, profile, price);
                return true;
            } catch (Exception e) {
                plugin.getLogger().severe("Error listing profile for sale: " + e.getMessage());
                seller.sendMessage(plugin.getConfigManager().getMessage("economy.sell-error"));
                return false;
            }
        }
    }
}
