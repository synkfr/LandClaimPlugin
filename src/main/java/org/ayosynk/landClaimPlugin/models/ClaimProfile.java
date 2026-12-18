package org.ayosynk.landClaimPlugin.models;

import java.util.concurrent.ConcurrentHashMap;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A single global claim profile per player.
 * All claimed land, permissions, roles, trusted players, and visitor flags
 * are attached to this profile. A player may own at most one ClaimProfile.
 */
public class ClaimProfile {
    // Use UUID based on namespace to guarantee no collision with real player UUIDs
    public static final UUID ADMIN_PROFILE_ID = UUID.nameUUIDFromBytes("landclaim.admin.profile".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    private final UUID profileId; // The unique ID of the profile (maps to owner_id in DB for backwards compatibility)
    private UUID realOwnerId; // The actual player UUID who owns the profile
    private String name;
    private String ownerAlias;

    // Concurrent collections: saves read these on a worker thread while game (or Folia region) threads change them.
    private final Set<ChunkPosition> ownedChunks = ConcurrentHashMap.newKeySet();
    private final Set<String> visitorFlags = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Set<String>> trustedPlayerFlags = new ConcurrentHashMap<>();
    private final Map<String, Role> roles = new ConcurrentHashMap<>();
    private final Map<UUID, String> memberRoles = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> allyFlags = new ConcurrentHashMap<>();
    private final Set<UUID> bannedPlayers = ConcurrentHashMap.newKeySet();
    private final Map<String, Warp> warps = new ConcurrentHashMap<>();
    private String claimColor; // Hex color string, e.g. "#00FF00", nullable (falls back to default)
    private String visualizationMode = "DISPLAY_ENTITY"; // "DISPLAY_ENTITY" or "PARTICLE"

    public static final String DEFAULT_ENTER_TITLE = "<color:#00E262>Entering <color:#FFFFFF><owner><color:#A0A0A0>'s Claim";
    public static final String DEFAULT_LEAVE_TITLE = "<color:#A0A0A0>Leaving <color:#FFFFFF><owner><color:#A0A0A0>'s Claim";

    // Title settings
    private boolean enterTitleEnabled = false;
    private String enterTitle = DEFAULT_ENTER_TITLE;
    private String enterTitleMode = "TITLE"; // "TITLE" or "SUBTITLE"
    private String leaveTitle = DEFAULT_LEAVE_TITLE;
    private String leaveTitleMode = "SUBTITLE"; // "TITLE" or "SUBTITLE"

    // PvP settings
    private boolean pvpEnabled = false;
    private long pvpTimerEnd = 0L;

    // Claim protection toggles
    private boolean tntEnabled = false;
    private boolean mobSpawningEnabled = true;
    private boolean hideFromLocatorBar = false;
    private boolean fluidFlowEnabled = false;

    // Bonus slots from purchasing
    private int bonusRoleSlots = 0;
    private int bonusMemberSlots = 0;
    private int bonusWarpSlots = 0;

    public ClaimProfile(UUID profileId, UUID realOwnerId, String name) {
        this.profileId = profileId;
        this.realOwnerId = realOwnerId;
        this.name = name;
        setupDefaultVisitorFlags();
        setupDefaultRoles();
    }

    public ClaimProfile(UUID ownerId, String name) {
        this.profileId = ownerId;
        this.realOwnerId = ownerId;
        this.name = name;
        setupDefaultVisitorFlags();
        setupDefaultRoles();
    }

    private void setupDefaultVisitorFlags() {
        org.ayosynk.landClaimPlugin.LandClaimPlugin plugin = org.ayosynk.landClaimPlugin.LandClaimPlugin.getInstance();
        if (plugin != null && plugin.getConfigManager() != null) {
            this.visitorFlags.addAll(plugin.getConfigManager().getDefaultVisitorFlags());
        } else {
            this.visitorFlags.add("DAMAGE_MONSTERS");
        }
    }

    private void setupDefaultRoles() {
        // Default Member Role (Basic Interact)
        Role memberRole = new Role(UUID.randomUUID(), this.profileId, "Member", 100);
        memberRole.addFlag("USE_DOORS");
        memberRole.addFlag("USE_TRAPDOORS");
        memberRole.addFlag("USE_FENCE_GATES");
        memberRole.addFlag("USE_CONTAINERS");
        memberRole.addFlag("USE_WORKSTATIONS");
        memberRole.addFlag("USE_BEDS");
        memberRole.addFlag("USE_REDSTONE");
        memberRole.addFlag("DAMAGE_MONSTERS");
        memberRole.addFlag("DAMAGE_ANIMALS");
        this.roles.put(memberRole.getName().toLowerCase(), memberRole);

        // Default CoOwner Role (All Permissions)
        Role coOwnerRole = new Role(UUID.randomUUID(), this.profileId, "CoOwner", 10);
        coOwnerRole.addFlag("USE_DOORS");
        coOwnerRole.addFlag("USE_TRAPDOORS");
        coOwnerRole.addFlag("USE_FENCE_GATES");
        coOwnerRole.addFlag("USE_CONTAINERS");
        coOwnerRole.addFlag("USE_WORKSTATIONS");
        coOwnerRole.addFlag("USE_BEDS");
        coOwnerRole.addFlag("USE_REDSTONE");
        coOwnerRole.addFlag("MANAGE_MEMBERS");
        coOwnerRole.addFlag("MANAGE_ROLES");
        coOwnerRole.addFlag("MANAGE_SETTINGS");
        coOwnerRole.addFlag("ADMIN_MENU");
        coOwnerRole.addFlag("USE_BUCKETS");
        coOwnerRole.addFlag("TRAMPLE_CROPS");
        coOwnerRole.addFlag("BLOCK_BREAK");
        coOwnerRole.addFlag("BLOCK_PLACE");
        coOwnerRole.addFlag("BLOCK_IGNITE");
        coOwnerRole.addFlag("DAMAGE_ANIMALS");
        coOwnerRole.addFlag("DAMAGE_MONSTERS");
        coOwnerRole.addFlag("BREED_ANIMALS");
        coOwnerRole.addFlag("SHEAR_ENTITIES");
        coOwnerRole.addFlag("TRADE_VILLAGERS");
        coOwnerRole.addFlag("FEED_ANIMALS");
        coOwnerRole.addFlag("LEASH_ENTITIES");
        coOwnerRole.addFlag("MODIFY_ARMOR_STANDS");
        coOwnerRole.addFlag("MODIFY_ITEM_FRAMES");
        coOwnerRole.addFlag("RIDE_VEHICLES");
        coOwnerRole.addFlag("MOUNT_ANIMALS");
        coOwnerRole.addFlag("PLACE_VEHICLES");
        coOwnerRole.addFlag("DESTROY_VEHICLES");
        coOwnerRole.addFlag("USE_ENDER_PEARLS");
        coOwnerRole.addFlag("USE_CHORUS_FRUIT");
        coOwnerRole.addFlag("PICKUP_ITEMS");
        coOwnerRole.addFlag("DROP_ITEMS");
        coOwnerRole.addFlag("MODIFY_SIGNS");
        coOwnerRole.addFlag("USE_FERTILIZER");
        coOwnerRole.addFlag("USE_LECTERNS");
        coOwnerRole.addFlag("USE_BELLS");
        coOwnerRole.addFlag("CLAIM_LAND");
        this.roles.put(coOwnerRole.getName().toLowerCase(), coOwnerRole);
    }

    // --- Owner ---
    
    public boolean canManage(org.bukkit.entity.Player player) {
        if (player.hasPermission("landclaim.admin")) return true;
        return isOwner(player.getUniqueId());
    }

    public UUID getProfileId() {
        return profileId;
    }

    public UUID getOwnerId() {
        return realOwnerId;
    }

    public void setOwnerId(UUID ownerId) {
        this.realOwnerId = ownerId;
    }

    public boolean isOwner(UUID playerId) {
        return realOwnerId.equals(playerId);
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getOwnerAlias() {
        return ownerAlias;
    }

    public void setOwnerAlias(String ownerAlias) {
        this.ownerAlias = ownerAlias;
    }

    public boolean isAdminClaim() {
        return ADMIN_PROFILE_ID.equals(realOwnerId);
    }

    public String getDisplayOwnerName() {
        if (realOwnerId.equals(ADMIN_PROFILE_ID)) {
            return "Admin";
        }
        if (ownerAlias != null && !ownerAlias.isEmpty()) {
            return ownerAlias;
        }
        return org.ayosynk.landClaimPlugin.util.PlayerLookup.resolveName(realOwnerId);
    }

    // --- PvP Settings ---

    public boolean isPvpEnabled() {
        return pvpEnabled;
    }

    public void setPvpEnabled(boolean pvpEnabled) {
        this.pvpEnabled = pvpEnabled;
    }

    public long getPvpTimerEnd() {
        return pvpTimerEnd;
    }

    public void setPvpTimerEnd(long pvpTimerEnd) {
        this.pvpTimerEnd = pvpTimerEnd;
    }

    // --- Claim Protection Toggles ---

    public boolean isTntEnabled() {
        return tntEnabled;
    }

    public void setTntEnabled(boolean tntEnabled) {
        this.tntEnabled = tntEnabled;
    }

    public boolean isMobSpawningEnabled() {
        return mobSpawningEnabled;
    }

    public void setMobSpawningEnabled(boolean mobSpawningEnabled) {
        this.mobSpawningEnabled = mobSpawningEnabled;
    }

    public boolean isHideFromLocatorBar() {
        return hideFromLocatorBar;
    }

    public void setHideFromLocatorBar(boolean hideFromLocatorBar) {
        this.hideFromLocatorBar = hideFromLocatorBar;
    }

    public boolean isFluidFlowEnabled() {
        return fluidFlowEnabled;
    }

    public void setFluidFlowEnabled(boolean fluidFlowEnabled) {
        this.fluidFlowEnabled = fluidFlowEnabled;
    }

    // --- Chunks ---

    public Set<ChunkPosition> getOwnedChunks() {
        return ownedChunks;
    }

    public void addChunk(ChunkPosition pos) {
        ownedChunks.add(pos);
    }

    public void removeChunk(ChunkPosition pos) {
        ownedChunks.remove(pos);
    }

    public boolean ownsChunk(ChunkPosition pos) {
        return ownedChunks.contains(pos);
    }

    // --- Visitor Flags (base permission layer) ---

    public Set<String> getVisitorFlags() {
        return visitorFlags;
    }

    public boolean hasVisitorFlag(String flag) {
        return visitorFlags.contains(flag.toUpperCase());
    }

    public void addVisitorFlag(String flag) {
        visitorFlags.add(flag.toUpperCase());
    }

    public void removeVisitorFlag(String flag) {
        visitorFlags.remove(flag.toUpperCase());
    }

    // --- Trusted Players (per-player permission overrides) ---

    public Map<UUID, Set<String>> getTrustedPlayerFlags() {
        return trustedPlayerFlags;
    }

    public boolean isTrusted(UUID playerId) {
        return trustedPlayerFlags.containsKey(playerId);
    }

    public Set<String> getTrustedFlags(UUID playerId) {
        return trustedPlayerFlags.get(playerId);
    }

    public void setTrustedFlags(UUID playerId, Set<String> flags) {
        trustedPlayerFlags.put(playerId, flags);
    }

    public void addTrustedPlayer(UUID playerId) {
        trustedPlayerFlags.putIfAbsent(playerId, ConcurrentHashMap.newKeySet());
    }

    public void removeTrustedPlayer(UUID playerId) {
        trustedPlayerFlags.remove(playerId);
    }

    // --- Roles (per-profile role definitions) ---

    public Map<String, Role> getRoles() {
        return roles;
    }

    public Role getRoleByName(String name) {
        return roles.get(name.toLowerCase());
    }

    public void addRole(Role role) {
        roles.put(role.getName().toLowerCase(), role);
    }

    public void removeRole(String name) {
        roles.remove(name.toLowerCase());
    }

    // --- Member Roles (player → role assignment) ---

    public Map<UUID, String> getMemberRoles() {
        return memberRoles;
    }

    public boolean isMember(UUID playerId) {
        return memberRoles.containsKey(playerId);
    }

    public String getMemberRole(UUID playerId) {
        return memberRoles.get(playerId);
    }

    public void setMemberRole(UUID playerId, String roleName) {
        if (roleName == null) {
            memberRoles.remove(playerId);
        } else {
            memberRoles.put(playerId, roleName);
        }
    }

    public void removeMember(UUID playerId) {
        memberRoles.remove(playerId);
    }

    // --- Allies (inter-claim permissions) ---

    public Map<UUID, Set<String>> getAllyFlags() {
        return allyFlags;
    }

    public boolean hasAlly(UUID allyOwnerId) {
        return allyFlags.containsKey(allyOwnerId);
    }

    public Set<String> getAllyFlags(UUID allyOwnerId) {
        return allyFlags.get(allyOwnerId);
    }

    public void setAllyFlags(UUID allyOwnerId, Set<String> flags) {
        allyFlags.put(allyOwnerId, flags);
    }

    public void addAlly(UUID allyOwnerId) {
        allyFlags.putIfAbsent(allyOwnerId, ConcurrentHashMap.newKeySet());
    }

    public void removeAlly(UUID allyOwnerId) {
        allyFlags.remove(allyOwnerId);
    }

    // --- Banned Players (hard entry denial) ---

    /**
     * Banned players are denied every flag and physically prevented from entering any
     * chunk owned by this profile. Unlike removing trust or membership, a ban persists
     * until the owner explicitly unbans the player — even if the player re-invites
     * themselves through a different path.
     */
    public Set<UUID> getBannedPlayers() {
        return bannedPlayers;
    }

    public boolean isBanned(UUID playerId) {
        return playerId != null && bannedPlayers.contains(playerId);
    }

    public void addBannedPlayer(UUID playerId) {
        if (playerId == null) return;
        bannedPlayers.add(playerId);
    }

    public void removeBannedPlayer(UUID playerId) {
        if (playerId == null) return;
        bannedPlayers.remove(playerId);
    }

    // --- Warps ---

    public Map<String, Warp> getWarps() {
        return warps;
    }

    public Warp getWarp(String name) {
        return warps.get(name.toLowerCase());
    }

    public void addWarp(Warp warp) {
        warps.put(warp.getName().toLowerCase(), warp);
    }

    public void removeWarp(String name) {
        warps.remove(name.toLowerCase());
    }

    // --- Claim Color ---

    public String getColoredName() {
        if (claimColor == null || claimColor.isEmpty()) {
            return name;
        }
        return "<" + claimColor + ">" + name + "</" + claimColor + ">";
    }

    public String getColoredOwnerName() {
        String ownerName = getDisplayOwnerName();
        if (claimColor == null || claimColor.isEmpty()) {
            return ownerName;
        }
        return "<" + claimColor + ">" + ownerName + "</" + claimColor + ">";
    }

    public String getLegacyColoredName() {
        if (claimColor == null || claimColor.isEmpty()) {
            return name;
        }
        return "&" + claimColor + name;
    }

    public String getLegacyColoredOwnerName() {
        String ownerName = getDisplayOwnerName();
        if (claimColor == null || claimColor.isEmpty()) {
            return ownerName;
        }
        return "&" + claimColor + ownerName;
    }

    public String getClaimColor() {
        return claimColor;
    }

    public void setClaimColor(String claimColor) {
        this.claimColor = claimColor;
    }

    // --- Visualization Mode ---

    public String getVisualizationMode() {
        return visualizationMode;
    }

    public void setVisualizationMode(String visualizationMode) {
        this.visualizationMode = visualizationMode;
    }

    // --- Title Settings ---

    public boolean isEnterTitleEnabled() {
        return enterTitleEnabled;
    }

    public void setEnterTitleEnabled(boolean enterTitleEnabled) {
        this.enterTitleEnabled = enterTitleEnabled;
    }

    public String getEnterTitle() {
        return enterTitle;
    }

    public void setEnterTitle(String enterTitle) {
        this.enterTitle = enterTitle;
    }

    public String getLeaveTitle() {
        return leaveTitle;
    }

    public void setLeaveTitle(String leaveTitle) {
        this.leaveTitle = leaveTitle;
    }

    public String getEnterTitleMode() {
        return enterTitleMode;
    }

    public void setEnterTitleMode(String enterTitleMode) {
        this.enterTitleMode = enterTitleMode;
    }

    public String getLeaveTitleMode() {
        return leaveTitleMode;
    }

    public void setLeaveTitleMode(String leaveTitleMode) {
        this.leaveTitleMode = leaveTitleMode;
    }

    // Getters and setters for bonus slots
    public int getBonusRoleSlots() {
        return bonusRoleSlots;
    }

    public void setBonusRoleSlots(int bonusRoleSlots) {
        this.bonusRoleSlots = bonusRoleSlots;
    }

    public int getBonusMemberSlots() {
        return bonusMemberSlots;
    }

    public void setBonusMemberSlots(int bonusMemberSlots) {
        this.bonusMemberSlots = bonusMemberSlots;
    }

    public int getBonusWarpSlots() {
        return bonusWarpSlots;
    }

    public void setBonusWarpSlots(int bonusWarpSlots) {
        this.bonusWarpSlots = bonusWarpSlots;
    }
}
