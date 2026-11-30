package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.api.economy.EconomyBridge;
import org.ayosynk.landClaimPlugin.gui.dialog.ClaimDialogs;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.entity.Player;

/**
 * Handles: /claim sell <profile> <price>.
 */
public class SellCommand implements LandClaimCommand {

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        claimRoot.then(Commands.literal("sell")
                .then(Commands.argument("profile", StringArgumentType.string())
                        .then(Commands.argument("price", DoubleArgumentType.doubleArg(0.01))
                                .executes(ctx -> {
                                    String profileName = StringArgumentType.getString(ctx, "profile");
                                    double price = DoubleArgumentType.getDouble(ctx, "price");
                                    return CommandHandler.runPlayer(ctx, null,
                                            (plugin, player) -> handleSell(plugin, player, profileName, price));
                                }))));
    }

    private void handleSell(LandClaimPlugin plugin, Player player, String profileName, double price) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();

        ClaimProfile targetProfile = null;
        for (ClaimProfile cp : claimManager.getAllProfiles()) {
            if (cp.isOwner(player.getUniqueId()) && cp.getName().equalsIgnoreCase(profileName)) {
                targetProfile = cp;
                break;
            }
        }
        if (targetProfile == null) {
            player.sendMessage(cm.getMessage("profile.not-owned-by-name", "<name>", profileName));
            return;
        }

        ClaimProfile activeProfile = claimManager.getActiveProfile(player);
        boolean isActive = activeProfile != null && activeProfile.getProfileId().equals(targetProfile.getProfileId());
        final ClaimProfile profileToSell = targetProfile;

        if (isActive) {
            ClaimDialogs.confirm(plugin, player,
                    cm.getRawTemplate("gui.confirm-sell-active"),
                    "",
                    () -> executeSell(plugin, player, profileToSell, price),
                    () -> player.sendMessage(cm.getMessage("economy.sell-cancelled")));
        } else {
            executeSell(plugin, player, profileToSell, price);
        }
    }

    private void executeSell(LandClaimPlugin plugin, Player player, ClaimProfile profile, double price) {
        EconomyBridge eco = EconomySupport.resolve(plugin);
        if (eco == null) {
            player.sendMessage(plugin.getConfigManager().getMessage("economy.disabled"));
            return;
        }
        eco.listProfileForSale(player, profile, price);
    }
}
