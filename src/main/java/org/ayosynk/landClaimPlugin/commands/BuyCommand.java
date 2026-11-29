package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.api.economy.EconomyBridge;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.models.ClaimPlayer;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.entity.Player;

/**
 * Handles: /claim buy claim [amount], /claim buy role|member|warp.
 */
public class BuyCommand implements LandClaimCommand {

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        claimRoot.then(Commands.literal("buy")
                .then(Commands.literal("claim")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null,
                                (plugin, player) -> handleBuyClaim(plugin, player, 1)))
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1))
                                .executes(ctx -> {
                                    int amount = IntegerArgumentType.getInteger(ctx, "amount");
                                    return CommandHandler.runPlayer(ctx, null,
                                            (plugin, player) -> handleBuyClaim(plugin, player, amount));
                                })))
                .then(Commands.literal("role")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null,
                                (plugin, player) -> handleBuySlot(plugin, player, SlotType.ROLE))))
                .then(Commands.literal("member")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null,
                                (plugin, player) -> handleBuySlot(plugin, player, SlotType.MEMBER))))
                .then(Commands.literal("warp")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null,
                                (plugin, player) -> handleBuySlot(plugin, player, SlotType.WARP)))));
    }

    private void handleBuyClaim(LandClaimPlugin plugin, Player player, int amount) {
        ConfigManager cm = plugin.getConfigManager();
        EconomyBridge eco = EconomySupport.resolve(plugin);
        if (eco == null || !eco.isLimitPurchasesEnabled()) {
            player.sendMessage(cm.getMessage("limit-purchases-disabled"));
            return;
        }
        if (amount <= 0) {
            player.sendMessage(cm.getMessage("economy.invalid-amount"));
            return;
        }

        ClaimPlayer cp = plugin.getCacheManager().getPlayerCache().getIfPresent(player.getUniqueId());
        int currentBonus = cp != null ? cp.getBonusClaimBlocks() : 0;
        int maxBonus = cm.getPluginConfig().limits.maxBonusClaimBlocks;
        if (maxBonus > 0 && (long) currentBonus + amount > maxBonus) {
            int remaining = Math.max(0, maxBonus - currentBonus);
            player.sendMessage(cm.getMessage("max-bonus-claim-blocks-reached",
                    "<amount>", String.valueOf(amount),
                    "<max>", String.valueOf(maxBonus),
                    "<remaining>", String.valueOf(remaining)));
            return;
        }
        int maxTotal = cm.getPluginConfig().limits.maxTotalClaimLimit;
        if (maxTotal > 0) {
            int currentLimit = plugin.getClaimManager().getClaimLimit(player);
            if ((long) currentLimit + amount > maxTotal) {
                int remaining = Math.max(0, maxTotal - currentLimit);
                player.sendMessage(cm.getMessage("max-total-claim-limit-reached",
                        "<amount>", String.valueOf(amount),
                        "<max>", String.valueOf(maxTotal),
                        "<remaining>", String.valueOf(remaining)));
                return;
            }
        }

        double totalCost = eco.getClaimBlockCost() * amount;
        if (!eco.chargePlayer(player, totalCost, "BUY_CLAIM_BLOCKS")) {
            return;
        }

        plugin.addBonusBlocks(player.getUniqueId(), amount).thenAccept(newTotal -> {
            player.sendMessage(cm.getMessage("economy.bought-claim-blocks",
                    "<amount>", String.valueOf(amount),
                    "<limit>", String.valueOf(plugin.getClaimManager().getClaimLimit(player))));
        });
    }

    private enum SlotType { ROLE, MEMBER, WARP }

    private void handleBuySlot(LandClaimPlugin plugin, Player player, SlotType type) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        EconomyBridge eco = EconomySupport.resolve(plugin);
        if (eco == null || !eco.isLimitPurchasesEnabled()) {
            player.sendMessage(cm.getMessage("limit-purchases-disabled"));
            return;
        }
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(cm.getMessage("no-profile"));
            return;
        }
        if (!profile.isOwner(player.getUniqueId())) {
            player.sendMessage(cm.getMessage("not-owner"));
            return;
        }

        double cost;
        String actionType;
        switch (type) {
            case ROLE -> {
                cost = eco.getRoleSlotCost();
                actionType = "BUY_ROLE_SLOT";
            }
            case MEMBER -> {
                cost = eco.getMemberSlotCost();
                actionType = "BUY_MEMBER_SLOT";
            }
            case WARP -> {
                cost = eco.getWarpSlotCost();
                actionType = "BUY_WARP_SLOT";
            }
            default -> {
                return;
            }
        }

        if (!eco.chargePlayer(player, cost, actionType)) {
            return;
        }

        switch (type) {
            case ROLE -> {
                profile.setBonusRoleSlots(profile.getBonusRoleSlots() + 1);
                claimManager.saveAndSync(profile);
                player.sendMessage(cm.getMessage("economy.bought-role-slot",
                        "<total>", String.valueOf(profile.getBonusRoleSlots())));
            }
            case MEMBER -> {
                profile.setBonusMemberSlots(profile.getBonusMemberSlots() + 1);
                claimManager.saveAndSync(profile);
                player.sendMessage(cm.getMessage("economy.bought-member-slot",
                        "<total>", String.valueOf(profile.getBonusMemberSlots())));
            }
            case WARP -> {
                profile.setBonusWarpSlots(profile.getBonusWarpSlots() + 1);
                claimManager.saveAndSync(profile);
                player.sendMessage(cm.getMessage("economy.bought-warp-slot",
                        "<total>", String.valueOf(profile.getBonusWarpSlots())));
            }
        }
    }
}
