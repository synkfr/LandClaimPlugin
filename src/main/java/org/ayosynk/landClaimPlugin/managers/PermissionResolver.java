package org.ayosynk.landClaimPlugin.managers;

import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.models.Role;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;

import java.util.Set;
import java.util.UUID;

/**
 * Central permission resolver implementing the 4-tier priority chain:
 * Owner > Role (Member/CoOwner/Custom) > Trusted > Visitor
 *
 * No merging — the first matching tier decides.
 */
public class PermissionResolver {

    /**
     * Check if a player has a specific permission flag in a profile.
     */
    public static boolean hasPermission(ClaimProfile profile, UUID playerId, String flag) {
        if (profile == null)
            return true; // unclaimed land — allow
        if (playerId == null)
            return false;

        LandClaimPlugin plugin = LandClaimPlugin.getInstance();
        if (plugin != null && plugin.getConfigManager() != null && plugin.getConfigManager().isRaidFlagOpen(flag)
                && !profile.isAdminClaim()) { // raids never open spawn or other admin claims
            return true;
        }

        // 0. Banned players are denied every flag — they are not welcome in the claim
        //    at all. Checked first so an admin-bypass permission or role membership
        //    cannot accidentally grant a banned player back their access.
        if (profile.isBanned(playerId))
            return false;

        // 1. Owner always passes
        if (profile.isOwner(playerId))
            return true;

        // 2. Check if player has a role (Member/CoOwner/Custom)
        String roleName = profile.getMemberRole(playerId);
        if (roleName != null) {
            Role role = profile.getRoleByName(roleName);
            if (role != null && role.hasFlag(flag)) {
                return true;
            }
        }

        // 3. Check if player is trusted (per-player override)
        if (profile.isTrusted(playerId)) {
            Set<String> trustedFlags = profile.getTrustedFlags(playerId);
            if (trustedFlags != null && trustedFlags.contains(flag.toUpperCase())) {
                return true;
            }
        }

        // 4. Check if player owns or belongs to an allied claim
        if (plugin != null && plugin.getClaimManager() != null && !profile.getAllyFlags().isEmpty()) {
            String upperFlag = flag.toUpperCase();
            for (var allyEntry : profile.getAllyFlags().entrySet()) {
                Set<String> allyFlags = allyEntry.getValue();
                if (allyFlags == null || !allyFlags.contains(upperFlag)) {
                    continue;
                }
                ClaimProfile allyProfile = plugin.getClaimManager().getProfile(allyEntry.getKey());
                if (allyProfile != null
                        && (allyProfile.isOwner(playerId) || allyProfile.getMemberRole(playerId) != null)) {
                    return true;
                }
            }
        }

        if (plugin != null && plugin.getConfigManager() != null && plugin.getConfigManager().isVisitorSettingsLocked()) {
            return plugin.getConfigManager().hasDefaultVisitorFlag(flag);
        }
        return profile.hasVisitorFlag(flag);
    }

    /**
     * Determine the player's status in a profile for display purposes.
     */
    public static String getPlayerStatus(ClaimProfile profile, UUID playerId) {
        if (profile == null)
            return "wilderness";
        if (profile.isOwner(playerId))
            return "owner";
        if (profile.isBanned(playerId))
            return "banned";
        if (profile.getMemberRole(playerId) != null)
            return "member";
        if (profile.isTrusted(playerId))
            return "trusted";
        return "visitor";
    }
}
