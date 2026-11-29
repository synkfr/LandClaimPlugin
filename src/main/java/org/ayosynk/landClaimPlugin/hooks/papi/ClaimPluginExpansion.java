package org.ayosynk.landClaimPlugin.hooks.papi;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.api.economy.EconomyBridge;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public class ClaimPluginExpansion extends PlaceholderExpansion {

    private final LandClaimPlugin plugin;

    public ClaimPluginExpansion(LandClaimPlugin plugin) {
        this.plugin = plugin;
    }

    private @Nullable EconomyBridge economy() {
        return Bukkit.getServicesManager().load(EconomyBridge.class);
    }

    @Override
    public @NotNull String getIdentifier() {
        return "claimplugin";
    }

    @Override
    public @NotNull String getAuthor() {
        return "synk";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer offlinePlayer, @NotNull String params) {
        if (offlinePlayer == null) return "";
        UUID playerId = offlinePlayer.getUniqueId();
        Player player = offlinePlayer.getPlayer();

        // 1. Claims
        if (params.equalsIgnoreCase("claims_current")) {
            return String.valueOf(plugin.getClaimManager().getTotalClaimedChunks(playerId));
        }

        if (params.equalsIgnoreCase("claims_max")) {
            if (player != null) {
                return String.valueOf(plugin.getClaimManager().getClaimLimit(player));
            }
            return String.valueOf(plugin.getClaimManager().getClaimLimit(playerId));
        }

        if (params.equalsIgnoreCase("cost_next_claim")) {
            EconomyBridge eco = economy();
            return eco != null ? eco.getNextClaimCostFormatted(playerId) : "$0.00";
        }

        // 2. Roles
        if (params.equalsIgnoreCase("roles_current")) {
            if (player != null) {
                ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
                if (profile != null) {
                    return String.valueOf(Math.max(0, profile.getRoles().size() - 2));
                }
            }
            return "0";
        }

        if (params.equalsIgnoreCase("roles_max")) {
            if (player != null) {
                ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
                if (profile != null) {
                    int maxRoles = 2;
                    for (org.bukkit.permissions.PermissionAttachmentInfo pai : player.getEffectivePermissions()) {
                        if (pai.getPermission().startsWith("landclaim.createrole.")) {
                            try {
                                int limit = Integer.parseInt(pai.getPermission().substring("landclaim.createrole.".length()));
                                if (limit + 2 > maxRoles) {
                                    maxRoles = limit + 2;
                                }
                            } catch (NumberFormatException ignored) {}
                        }
                    }
                    return String.valueOf(maxRoles - 2 + profile.getBonusRoleSlots());
                }
            }
            return "0";
        }

        if (params.equalsIgnoreCase("cost_next_role_slot")) {
            EconomyBridge eco = economy();
            return (eco != null && eco.isLimitPurchasesEnabled()) ? eco.format(eco.getRoleSlotCost()) : "$0.00";
        }

        // 3. Members
        if (params.equalsIgnoreCase("members_current")) {
            if (player != null) {
                ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
                if (profile != null) {
                    return String.valueOf(profile.getMemberRoles().size());
                }
            }
            return "0";
        }

        if (params.equalsIgnoreCase("members_max")) {
            if (player != null) {
                ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
                if (profile != null) {
                    return String.valueOf(plugin.getConfigManager().getPluginConfig().limits.maxClaimMembers + profile.getBonusMemberSlots());
                }
            }
            return "0";
        }

        if (params.equalsIgnoreCase("cost_next_member_slot")) {
            EconomyBridge eco = economy();
            return (eco != null && eco.isLimitPurchasesEnabled()) ? eco.format(eco.getMemberSlotCost()) : "$0.00";
        }

        // 4. Warps
        if (params.equalsIgnoreCase("warps_current")) {
            return String.valueOf(plugin.getWarpManager().getWarpCount(playerId));
        }

        if (params.equalsIgnoreCase("warps_max")) {
            if (player != null) {
                return String.valueOf(plugin.getWarpManager().getWarpLimit(player));
            }
            return "0";
        }

        if (params.equalsIgnoreCase("cost_next_warp_slot")) {
            EconomyBridge eco = economy();
            return (eco != null && eco.isLimitPurchasesEnabled()) ? eco.format(eco.getWarpSlotCost()) : "$0.00";
        }

        return null;
    }
}
