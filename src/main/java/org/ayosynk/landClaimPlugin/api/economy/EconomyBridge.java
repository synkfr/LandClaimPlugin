package org.ayosynk.landClaimPlugin.api.economy;

import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.entity.Player;

/**
 * Service interface implemented by companion economy addons (such as LandClaimPlugin-Economy)
 * and registered in Bukkit's {@link org.bukkit.plugin.ServicesManager}.
 *
 * <p>Allows LandClaimPlugin's {@code /claim buy} and {@code /claim sell} commands to charge
 * players and list claims without reflection. When no registered service exists, callers can
 * still fall back cleanly to legacy plugin lookups.</p>
 */
public interface EconomyBridge {

    boolean isLimitPurchasesEnabled();

    double getClaimBlockCost();

    double getRoleSlotCost();

    double getMemberSlotCost();

    double getWarpSlotCost();

    /**
     * Format a currency amount for user-facing messages.
     */
    String format(double amount);

    /**
     * Check whether {@code player} can afford {@code amount}.
     */
    double getBalance(Player player);

    /**
     * Withdraw {@code amount} from {@code player} and record {@code actionType}.
     */
    boolean chargePlayer(Player player, double amount, String actionType);

    /**
     * List a claim profile on the economy addon's marketplace.
     */
    boolean listProfileForSale(Player seller, ClaimProfile profile, double price);

    /**
     * Format the cost of {@code playerId}'s next chunk claim for placeholders.
     */
    default String getNextClaimCostFormatted(java.util.UUID playerId) {
        return format(0.0);
    }

    /**
     * Returns true when {@code profileId} is locked by an active market listing or auction.
     */
    default boolean isClaimLocked(java.util.UUID profileId) {
        return false;
    }
}
