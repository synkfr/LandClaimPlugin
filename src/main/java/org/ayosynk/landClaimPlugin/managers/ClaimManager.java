package org.ayosynk.landClaimPlugin.managers;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.models.Warp;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ClaimManager {
    private final LandClaimPlugin plugin;
    private final ConfigManager configManager;

    // Map of <ReceiverProfileOwnerId, Set<SenderProfileOwnerId>> for pending ally
    // invites
    private final Map<UUID, Set<UUID>> pendingAllyInvites = new HashMap<>();

    // Pending member invites: Invitee UUID -> Owner UUID
    private final Map<UUID, UUID> pendingMemberInvites = new ConcurrentHashMap<>();

    // Pending trust invites: Invitee UUID -> Owner UUID
    private final Map<UUID, UUID> pendingTrustInvites = new ConcurrentHashMap<>();
    
    // Spatial index: ChunkPosition -> ClaimProfile for O(1) lookups
    private final Map<ChunkPosition, ClaimProfile> chunkToProfileMap = new ConcurrentHashMap<>();
    private final Map<UUID, ClaimProfile> profileByIdMap = new ConcurrentHashMap<>();
    
    // Helper methods for spatial index management (package-private for RedisManager access)
    public void addToSpatialIndex(ChunkPosition chunk, ClaimProfile profile) {
        chunkToProfileMap.put(chunk, profile);
        if (profile != null && profile.getProfileId() != null) {
            profileByIdMap.put(profile.getProfileId(), profile);
        }
    }
    
    void removeFromSpatialIndex(ChunkPosition chunk) {
        chunkToProfileMap.remove(chunk);
    }
    
    void rebuildProfileIndex(ClaimProfile profile) {
        // Remove all existing entries for this profile
        chunkToProfileMap.values().removeIf(p -> p.getProfileId().equals(profile.getProfileId()));
        if (profile.getProfileId() != null) {
            profileByIdMap.put(profile.getProfileId(), profile);
        }
        // Add all current chunks
        for (ChunkPosition chunk : profile.getOwnedChunks()) {
            chunkToProfileMap.put(chunk, profile);
        }
    }
    
    void removeAllChunksForProfile(UUID ownerId) {
        chunkToProfileMap.values().removeIf(p -> p.getProfileId().equals(ownerId));
    }

    public ClaimManager(LandClaimPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
    }

    public void initialize() {
        loadProfiles();
    }

    // ========== Profile-based methods ==========

    /**
     * Load all profiles from the database into the cache and rebuild spatial index.
     */
    public void loadProfiles() {
        plugin.getLogger().info("Loading claim profiles from database...");
        plugin.getDatabaseManager().getProfileDao().getAllProfiles()
            .thenAccept(profiles -> {
                // Clear existing spatial index
                chunkToProfileMap.clear();
                profileByIdMap.clear();
                
                for (ClaimProfile profile : profiles) {
                    // Populate warps from WarpManager
                    Map<String, Warp> profileWarps = plugin.getWarpManager().getWarps(profile.getProfileId());
                    if (!profileWarps.isEmpty()) {
                        for (Warp warp : profileWarps.values()) {
                            profile.addWarp(warp);
                        }
                    }
                    // Add to cache
                    plugin.getCacheManager().getProfileCache().put(profile.getProfileId(), profile);
                    if (profile.getProfileId() != null) {
                        profileByIdMap.put(profile.getProfileId(), profile);
                    }
                    // Update spatial index for all chunks
                    for (ChunkPosition chunk : profile.getOwnedChunks()) {
                        chunkToProfileMap.put(chunk, profile);
                    }
                }
                plugin.getLogger().info("Loaded " + profiles.size() + " claim profiles. Spatial index contains " + 
                        chunkToProfileMap.size() + " chunks.");
            })
            .exceptionally(throwable -> {
                plugin.getLogger().severe("Failed to load claim profiles: " + throwable.getMessage());
                throwable.printStackTrace();
                return null;
            });
    }

    /**
     * Get all cached profiles.
     */
    public Collection<ClaimProfile> getAllProfiles() {
        return plugin.getCacheManager().getProfileCache().asMap().values();
    }

    /**
     * Look up a claim profile by its unique ID in O(1).
     *
     * @return the profile, or null if no claim with that ID is currently loaded
     */
    public ClaimProfile getProfileById(UUID profileId) {
        if (profileId == null) return null;
        ClaimProfile direct = profileByIdMap.get(profileId);
        if (direct != null) return direct;
        for (ClaimProfile p : getAllProfiles()) {
            if (profileId.equals(p.getProfileId())) {
                profileByIdMap.put(profileId, p);
                return p;
            }
        }
        return null;
    }

    /**
     * Get the profile that owns a specific chunk position.
     * Uses spatial index for O(1) lookup.
     */
    public ClaimProfile getProfileAt(ChunkPosition pos) {
        return chunkToProfileMap.get(pos);
    }

    /**
     * Get a player's own profile (they must be the owner).
     */
    public ClaimProfile getProfile(UUID ownerId) {
        return plugin.getCacheManager().getProfileCache().getIfPresent(ownerId);
    }

    /**
     * Get the active profile for a player.
     * If multi-profiles are disabled, returns their default owned profile.
     * If enabled, returns the profile selected as active (or the first owned/member profile).
     */
    public ClaimProfile getActiveProfile(Player player) {
        if (!plugin.getConfigManager().isMultiProfilesEnabled()) {
            return getProfile(player.getUniqueId());
        }
        
        org.ayosynk.landClaimPlugin.models.ClaimPlayer cp = plugin.getCacheManager().getPlayerCache().getIfPresent(player.getUniqueId());
        if (cp != null && cp.getActiveProfileId() != null) {
            ClaimProfile active = getProfile(cp.getActiveProfileId());
            if (active != null && (active.isOwner(player.getUniqueId()) || active.isMember(player.getUniqueId()))) {
                return active;
            }
        }
        
        // Fallback to first owned profile
        java.util.List<ClaimProfile> owned = getOwnedProfiles(player.getUniqueId());
        if (!owned.isEmpty()) {
            ClaimProfile first = owned.get(0);
            if (cp != null) {
                cp.setActiveProfileId(first.getProfileId());
                plugin.getDatabaseManager().getPlayerDao().savePlayer(cp);
            }
            return first;
        }
        
        return null;
    }

    /**
     * Get all profiles owned by a player.
     */
    public java.util.List<ClaimProfile> getOwnedProfiles(UUID realOwnerId) {
        java.util.List<ClaimProfile> owned = new java.util.ArrayList<>();
        for (ClaimProfile profile : plugin.getCacheManager().getProfileCache().asMap().values()) {
            if (profile.isOwner(realOwnerId)) {
                owned.add(profile);
            }
        }
        return owned;
    }

    /**
     * Get total chunks claimed across all profiles owned by a player.
     */
    public int getTotalClaimedChunks(UUID realOwnerId) {
        int total = 0;
        for (ClaimProfile profile : getOwnedProfiles(realOwnerId)) {
            total += profile.getOwnedChunks().size();
        }
        return total;
    }

    /**
     * Get a profile by its global name or by the owner's username.
     */
    public ClaimProfile getProfileByNameOrOwner(String query) {
        // 1. Try exact match for claim name
        for (ClaimProfile profile : plugin.getCacheManager().getProfileCache().asMap().values()) {
            if (profile.getName().equalsIgnoreCase(query)) {
                return profile;
            }
        }
        
        // 2. Try match for owner's username
        for (ClaimProfile profile : plugin.getCacheManager().getProfileCache().asMap().values()) {
            String ownerName = org.ayosynk.landClaimPlugin.util.PlayerLookup.resolveName(profile.getOwnerId());
            if (!ownerName.equals(profile.getOwnerId().toString()) && ownerName.equalsIgnoreCase(query)) {
                return profile;
            }
        }
        return null;
    }

    /**
     * Get a profile by its global name (only claim name).
     */
    public ClaimProfile getProfileByName(String name) {
        for (ClaimProfile profile : plugin.getCacheManager().getProfileCache().asMap().values()) {
            if (profile.getName().equalsIgnoreCase(name)) {
                return profile;
            }
        }
        return null;
    }

    /**
     * Check if a claim name is globally unique.
     */
    public boolean isClaimNameUnique(String name) {
        return getProfileByName(name) == null;
    }

    /**
     * Check if a chunk is claimed by any profile.
     */
    public boolean isChunkClaimed(ChunkPosition pos) {
        return getProfileAt(pos) != null;
    }

    /**
     * Get the owner UUID of the chunk, or null if unclaimed.
     */
    public UUID getChunkOwner(ChunkPosition pos) {
        ClaimProfile profile = getProfileAt(pos);
        return profile != null ? profile.getProfileId() : null;
    }

    /**
     * Get total number of claimed chunks across all profiles.
     */
    public int getTotalClaims() {
        int total = 0;
        for (ClaimProfile profile : plugin.getCacheManager().getProfileCache().asMap().values()) {
            total += profile.getOwnedChunks().size();
        }
        return total;
    }

    // ========== Ally Invites ==========

    public void addAllyInvite(UUID receiverOwnerId, UUID senderOwnerId) {
        pendingAllyInvites.computeIfAbsent(receiverOwnerId, k -> new HashSet<>()).add(senderOwnerId);
    }

    public void removeAllyInvite(UUID receiverOwnerId, UUID senderOwnerId) {
        Set<UUID> senders = pendingAllyInvites.get(receiverOwnerId);
        if (senders != null) {
            senders.remove(senderOwnerId);
            if (senders.isEmpty()) {
                pendingAllyInvites.remove(receiverOwnerId);
            }
        }
    }

    public void sendAllyInvite(Player sender, ClaimProfile targetProfile) {
        addAllyInvite(targetProfile.getProfileId(), sender.getUniqueId());
        sender.sendMessage(configManager.getMessage("ally-invite-sent", "<name>", targetProfile.getName()));

        Player targetOwner = Bukkit.getPlayer(targetProfile.getProfileId());
        if (targetOwner != null && targetOwner.isOnline()) {
            targetOwner.sendMessage(configManager.getMessage("ally-invite-received", "<name>", sender.getName()));
        }
    }

    public boolean hasAllyInvite(UUID receiverOwnerId, UUID senderOwnerId) {
        Set<UUID> senders = pendingAllyInvites.get(receiverOwnerId);
        return senders != null && senders.contains(senderOwnerId);
    }

    // ========== Member Invites ==========

    public void sendMemberInvite(Player sender, Player target, ClaimProfile profile) {
        org.ayosynk.landClaimPlugin.api.event.ClaimMemberAddEvent event =
                new org.ayosynk.landClaimPlugin.api.event.ClaimMemberAddEvent(profile, target.getUniqueId(), sender);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return;

        pendingMemberInvites.put(target.getUniqueId(), profile.getProfileId());

        sender.sendMessage(configManager.getMessage("member-invited", "<player>", target.getName()));
        target.sendMessage(configManager.getMessage("invite-received", "<owner>", profile.getName()));
    }

    public UUID getAndRemoveMemberInvite(UUID inviteeId) {
        return pendingMemberInvites.remove(inviteeId);
    }

    // ========== Trust Invites ==========

    public void sendTrustInvite(Player sender, Player target, ClaimProfile profile) {
        org.ayosynk.landClaimPlugin.api.event.ClaimTrustAddEvent event =
                new org.ayosynk.landClaimPlugin.api.event.ClaimTrustAddEvent(profile, target.getUniqueId(), sender);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return;

        pendingTrustInvites.put(target.getUniqueId(), sender.getUniqueId());

        sender.sendMessage(configManager.getMessage("trust-invited", "<player>", target.getName()));
        target.sendMessage(configManager.getMessage("trust-invite-received", "<owner>", sender.getName()));
    }

    public UUID getAndRemoveTrustInvite(UUID inviteeId) {
        return pendingTrustInvites.remove(inviteeId);
    }

    /**
     * Get all profiles where the player is a member.
     */
    public java.util.List<ClaimProfile> getMemberProfiles(UUID playerId) {
        java.util.List<ClaimProfile> list = new java.util.ArrayList<>();
        for (ClaimProfile profile : plugin.getCacheManager().getProfileCache().asMap().values()) {
            if (profile.isMember(playerId)) {
                list.add(profile);
            }
        }
        return list;
    }

    /**
     * Check if a player can create a profile.
     * They cannot if they already own one, or if they are a member/trusted in others
     * beyond what's allowed.
     */
    public boolean canCreateProfile(UUID playerId) {
        if (plugin.getConfigManager().isMultiProfilesEnabled()) {
            return true; // Limit checks handled individually when creating profile.
        }

        if (getProfile(playerId) != null) return false;
        
        for (ClaimProfile profile : plugin.getCacheManager().getProfileCache().asMap().values()) {
            if (profile.isMember(playerId)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Create or get the player's profile, then claim the given chunk.
     * Auto-creates a profile if the player doesn't have one.
     * Supports Delegated Claiming if the player has the CLAIM_LAND role flag.
     */
    public boolean claimChunk(Player player, Chunk chunk) {
        // Enforce landclaim.claim at the lowest level so /claim, auto-claim,
        // the claim-map GUI click, and any API caller all respect the permission.
        if (!player.hasPermission("landclaim.claim") && !player.hasPermission("landclaim.admin")) {
            player.sendMessage(configManager.getMessage("access-denied"));
            return false;
        }

        String worldName = chunk.getWorld().getName();
        if (configManager.isWorldBlocked(worldName)) {
            player.sendMessage(configManager.getMessage("world-blocked"));
            return false;
        }

        ChunkPosition pos = new ChunkPosition(chunk);
        if (isChunkClaimed(pos)) {
            UUID owner = getChunkOwner(pos);
            ClaimProfile ownerProfile = getProfile(owner);
            String ownerName = ownerProfile != null
                    ? ownerProfile.getDisplayOwnerName()
                    : (owner != null ? org.ayosynk.landClaimPlugin.util.PlayerLookup.resolveName(owner) : "Unknown");
            player.sendMessage(
                    configManager.getMessage("already-claimed", "<owner>", ownerName));
            return false;
        }

        UUID playerId = player.getUniqueId();
        ClaimProfile targetProfile = getActiveProfile(player);

        // Delegated claiming check
        if (targetProfile == null) {
            java.util.List<ClaimProfile> memberProfiles = getMemberProfiles(playerId);
            if (!memberProfiles.isEmpty()) {
                // Find one where they have CLAIM_LAND
                ClaimProfile delegated = null;
                for (ClaimProfile mp : memberProfiles) {
                    String roleName = mp.getMemberRole(playerId);
                    if (roleName != null) {
                        org.ayosynk.landClaimPlugin.models.Role role = mp.getRoleByName(roleName);
                        if (role != null && role.hasFlag("CLAIM_LAND")) {
                            delegated = mp;
                            break;
                        }
                    }
                }

                if (delegated != null) {
                    targetProfile = delegated;
                } else {
                    player.sendMessage(configManager.getMessage("cannot-claim-as-member"));
                    return false;
                }
            } else {
                // Not a member anywhere, create their own profile
                String defaultName = player.getName() + "'s Claim";
                targetProfile = new ClaimProfile(playerId, defaultName);
                plugin.getCacheManager().getProfileCache().put(playerId, targetProfile); // Pre-cache so limits work
            }
        }

        int claimLimit = getClaimLimit(targetProfile.getOwnerId());
        int currentTotalChunks = targetProfile.getOwnedChunks().size();
        int globalTotalChunks = getTotalClaimedChunks(targetProfile.getOwnerId());

        if (globalTotalChunks >= claimLimit) {
            player.sendMessage(configManager.getMessage("claim-limit-reached", "<limit>", String.valueOf(claimLimit)));
            return false;
        }

        if (configManager.requireConnectedClaims() && currentTotalChunks > 0) {
            boolean isConnected = isConnectedToOwnChunks(pos, targetProfile);
            if (!isConnected) {
                player.sendMessage(configManager.getMessage("not-connected"));
                return false;
            }
        }

        int worldGuardGap = configManager.getWorldGuardGap();
        if (isTooCloseToWorldGuardRegion(pos, worldGuardGap)) {
            player.sendMessage(worldGuardGap > 0
                    ? configManager.getMessage("too-close-to-worldguard", "<gap>", String.valueOf(worldGuardGap))
                    : configManager.getMessage("worldguard-blocked"));
            return false;
        }

        int minGap = configManager.getMinClaimGap();
        if (minGap > 0) {
            if (isTooCloseToOtherProfile(worldName, pos, targetProfile.getProfileId(), minGap)) { // ensure targetProfile owner ID
                player.sendMessage(
                        configManager.getMessage("too-close-to-other-claim", "<gap>", String.valueOf(minGap)));
                return false;
            }
        }

        org.ayosynk.landClaimPlugin.api.event.ClaimCreateEvent createEvent = new org.ayosynk.landClaimPlugin.api.event.ClaimCreateEvent(targetProfile, pos, playerId);
        Bukkit.getPluginManager().callEvent(createEvent);
        if (createEvent.isCancelled()) {
            return false;
        }

        targetProfile.addChunk(pos);
        addToSpatialIndex(pos, targetProfile);

        // Save to cache
        plugin.getCacheManager().getProfileCache().put(targetProfile.getProfileId(), targetProfile);

        // Save to DB async
        saveAndSync(targetProfile);

        plugin.getVisualizationManager().invalidateCache(playerId);
        plugin.getHookManager().refreshMapHooks();
        return true;
    }

    /**
     * Claim all valid chunks within a square radius around a center chunk.
     */
    public int claimRadius(Player player, Chunk centerChunk, int radius) {
        if (!player.hasPermission("landclaim.claim") && !player.hasPermission("landclaim.admin")) {
            player.sendMessage(configManager.getMessage("access-denied"));
            return 0;
        }

        if (radius < 1 || radius > 5) {
            player.sendMessage(configManager.getMessage("invalid-radius"));
            return 0;
        }

        String worldName = centerChunk.getWorld().getName();
        if (configManager.isWorldBlocked(worldName)) {
            player.sendMessage(configManager.getMessage("world-blocked"));
            return 0;
        }

        UUID playerId = player.getUniqueId();
        ClaimProfile targetProfile = getActiveProfile(player);

        if (targetProfile == null) {
            java.util.List<ClaimProfile> memberProfiles = getMemberProfiles(playerId);
            if (!memberProfiles.isEmpty()) {
                for (ClaimProfile mp : memberProfiles) {
                    String roleName = mp.getMemberRole(playerId);
                    if (roleName != null) {
                        org.ayosynk.landClaimPlugin.models.Role role = mp.getRoleByName(roleName);
                        if (role != null && role.hasFlag("CLAIM_LAND")) {
                            targetProfile = mp;
                            break;
                        }
                    }
                }
                if (targetProfile == null) {
                    player.sendMessage(configManager.getMessage("cannot-claim-as-member"));
                    return 0;
                }
            } else {
                String defaultName = player.getName() + "'s Claim";
                targetProfile = new ClaimProfile(playerId, defaultName);
                plugin.getCacheManager().getProfileCache().put(playerId, targetProfile);
            }
        }

        int claimLimit = getClaimLimit(targetProfile.getOwnerId());
        int globalTotalChunks = getTotalClaimedChunks(targetProfile.getOwnerId());

        int centerX = centerChunk.getX();
        int centerZ = centerChunk.getZ();

        List<ChunkPosition> candidates = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                candidates.add(new ChunkPosition(worldName, centerX + dx, centerZ + dz));
            }
        }

        // Sort by distance from center so closest chunks are claimed first
        candidates.sort(Comparator.comparingInt(p -> Math.abs(p.x() - centerX) + Math.abs(p.z() - centerZ)));

        int worldGuardGap = configManager.getWorldGuardGap();
        int minGap = configManager.getMinClaimGap();
        boolean requireConnected = configManager.requireConnectedClaims();

        Set<ChunkPosition> newlyClaimed = new HashSet<>();

        for (ChunkPosition pos : candidates) {
            if (globalTotalChunks >= claimLimit) {
                break;
            }

            if (isChunkClaimed(pos)) {
                continue;
            }

            if (isTooCloseToWorldGuardRegion(pos, worldGuardGap)) {
                continue;
            }

            if (minGap > 0 && isTooCloseToOtherProfile(worldName, pos, targetProfile.getProfileId(), minGap)) {
                continue;
            }

            if (requireConnected && targetProfile.getOwnedChunks().size() > 0) {
                boolean connected = isConnectedToOwnChunks(pos, targetProfile);
                if (!connected) {
                    for (ChunkPosition nc : newlyClaimed) {
                        if (pos.isAdjacentTo(nc, configManager.allowDiagonalConnections())) {
                            connected = true;
                            break;
                        }
                    }
                }
                if (!connected) {
                    continue;
                }
            }

            org.ayosynk.landClaimPlugin.api.event.ClaimCreateEvent createEvent =
                    new org.ayosynk.landClaimPlugin.api.event.ClaimCreateEvent(targetProfile, pos, playerId);
            Bukkit.getPluginManager().callEvent(createEvent);
            if (createEvent.isCancelled()) {
                continue;
            }

            targetProfile.addChunk(pos);
            addToSpatialIndex(pos, targetProfile);
            newlyClaimed.add(pos);
            globalTotalChunks++;
        }

        if (newlyClaimed.isEmpty()) {
            player.sendMessage(configManager.getMessage("claim-failed"));
            return 0;
        }

        plugin.getCacheManager().getProfileCache().put(targetProfile.getProfileId(), targetProfile);
        saveAndSync(targetProfile);

        plugin.getVisualizationManager().invalidateCache(playerId);
        plugin.getVisualizationManager().showTemporary(player);
        plugin.getHookManager().refreshMapHooks();
        plugin.getListenerManager().getEventListener().updatePlayerClaimCache(player);

        player.sendMessage(configManager.getMessage("claim-radius-success",
                "<count>", String.valueOf(newlyClaimed.size()),
                "<radius>", String.valueOf(radius),
                "<chunks>", String.valueOf(targetProfile.getOwnedChunks().size()),
                "<limit>", String.valueOf(claimLimit)));
        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.5f);
        return newlyClaimed.size();
    }

    /**
     * Unclaim all owned chunks within a square radius around a center chunk.
     */
    public int unclaimRadius(Player player, Chunk centerChunk, int radius) {
        if (radius < 1 || radius > 5) {
            player.sendMessage(configManager.getMessage("invalid-radius"));
            return 0;
        }

        ClaimProfile profile = getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(configManager.getMessage("no-profile"));
            return 0;
        }

        if (!profile.isOwner(player.getUniqueId()) && !player.hasPermission("landclaim.admin")) {
            player.sendMessage(configManager.getMessage("not-owner"));
            return 0;
        }
        if (isClaimLocked(player, profile)) {
            return 0;
        }

        String worldName = centerChunk.getWorld().getName();
        int centerX = centerChunk.getX();
        int centerZ = centerChunk.getZ();

        List<ChunkPosition> toUnclaim = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                ChunkPosition pos = new ChunkPosition(worldName, centerX + dx, centerZ + dz);
                if (profile.getOwnedChunks().contains(pos)) {
                    toUnclaim.add(pos);
                }
            }
        }

        if (toUnclaim.isEmpty()) {
            player.sendMessage(configManager.getMessage("not-in-claim"));
            return 0;
        }

        for (ChunkPosition pos : toUnclaim) {
            profile.removeChunk(pos);
            removeFromSpatialIndex(pos);
            org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent deleteEvent =
                    new org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent(profile, pos, player.getUniqueId(),
                            org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent.DeleteReason.PLAYER_ABANDON);
            Bukkit.getPluginManager().callEvent(deleteEvent);
        }

        plugin.getCacheManager().getProfileCache().put(profile.getProfileId(), profile);
        saveAndSync(profile);

        plugin.getVisualizationManager().invalidateCache(player.getUniqueId());
        plugin.getVisualizationManager().showTemporary(player);
        plugin.getHookManager().refreshMapHooks();
        plugin.getListenerManager().getEventListener().updatePlayerClaimCache(player);

        player.sendMessage(configManager.getMessage("unclaim-radius-success",
                "<count>", String.valueOf(toUnclaim.size()),
                "<radius>", String.valueOf(radius),
                "<chunks>", String.valueOf(profile.getOwnedChunks().size()),
                "<limit>", String.valueOf(getClaimLimit(profile.getOwnerId()))));
        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.8f);
        return toUnclaim.size();
    }

    /**
     * Checks whether {@code profile} is locked by an active market listing or auction
     * for non-admin players and sends the lock error if so.
     */
    public boolean isClaimLocked(Player actor, ClaimProfile profile) {
        if (profile == null) return false;
        if (actor != null && actor.hasPermission("landclaim.admin")) return false;
        org.ayosynk.landClaimPlugin.api.economy.EconomyBridge eco =
                Bukkit.getServicesManager().load(org.ayosynk.landClaimPlugin.api.economy.EconomyBridge.class);
        if (eco != null && eco.isClaimLocked(profile.getProfileId())) {
            if (actor != null) {
                actor.sendMessage(configManager.getMessage("economy.claim-locked"));
            }
            return true;
        }
        return false;
    }

    /**
     * Unclaim a single chunk from its owning profile.
     */
    public boolean unclaimChunk(Chunk chunk) {
        return unclaimChunk(chunk, null, org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent.DeleteReason.PLAYER_ABANDON);
    }

    /**
     * Unclaim a single chunk from its owning profile with explicit actor and delete reason.
     */
    public boolean unclaimChunk(Chunk chunk, UUID deleterId,
                                org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent.DeleteReason reason) {
        ChunkPosition pos = new ChunkPosition(chunk);
        ClaimProfile profile = getProfileAt(pos);
        if (profile == null)
            return false;

        UUID owner = profile.getProfileId();
        profile.removeChunk(pos);
        removeFromSpatialIndex(pos);

        // If the profile has no more chunks, keep the profile (owner may reclaim later)
        plugin.getCacheManager().getProfileCache().put(owner, profile);
        saveAndSync(profile);

        // Fire ClaimDeleteEvent
        org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent deleteEvent =
                new org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent(profile, pos, deleterId, reason);
        Bukkit.getPluginManager().callEvent(deleteEvent);

        plugin.getVisualizationManager().invalidateCache(owner);
        plugin.getHookManager().refreshMapHooks();
        return true;
    }

    public int deleteProfile(UUID profileId, org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent.DeleteReason reason) {
        ClaimProfile found = getProfileById(profileId);
        if (found == null) {
            found = getProfile(profileId);
        }
        if (found == null) {
            return 0;
        }
        final ClaimProfile profile = found;

        int count = profile.getOwnedChunks().size();
        UUID ownerId = profile.getOwnerId();

        java.util.List<ChunkPosition> chunks = new java.util.ArrayList<>(profile.getOwnedChunks());
        for (ChunkPosition chunk : chunks) {
            removeFromSpatialIndex(chunk);
            org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent deleteEvent =
                    new org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent(profile, chunk, ownerId, reason);
            Bukkit.getPluginManager().callEvent(deleteEvent);
        }

        plugin.getCacheManager().getProfileCache().invalidate(profile.getProfileId());
        profileByIdMap.remove(profile.getProfileId());

        plugin.getDatabaseManager().getProfileDao().deleteProfile(profile.getProfileId())
            .thenRun(() -> {
                if (plugin.getRedisManager() != null) {
                    plugin.getRedisManager().publishUpdate("INVALIDATE_PROFILE", profile.getProfileId());
                }
            })
            .exceptionally(throwable -> {
                plugin.getLogger().severe("Failed to delete profile for " + profile.getProfileId() + ": " + throwable.getMessage());
                throwable.printStackTrace();
                return null;
            });

        plugin.getVisualizationManager().invalidateCache(profile.getProfileId());
        plugin.getHookManager().refreshMapHooks();
        if (plugin.getLocatorBarManager() != null) {
            plugin.getLocatorBarManager().refreshClaim(profile);
        }
        return count;
    }

    /**
     * Abandon the player's entire profile — unclaim all chunks and delete all data.
     */
    public int abandonProfile(UUID playerId) {
        return deleteProfile(playerId, org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent.DeleteReason.PLAYER_ABANDON);
    }

    /**
     * Transfer ownership of an entire profile to a new owner.
     */
    public boolean transferOwnership(UUID oldOwnerId, UUID newOwnerId) {
        ClaimProfile profile = getProfile(oldOwnerId);
        if (profile == null)
            return false;

        // New owner cannot already own a profile
        if (getProfile(newOwnerId) != null)
            return false;

        // Remove from old owner cache
        plugin.getCacheManager().getProfileCache().invalidate(oldOwnerId);

        // Transfer
        profile.removeMember(newOwnerId);
        profile.removeTrustedPlayer(newOwnerId);
        profile.setOwnerId(newOwnerId);

        // Save under new owner
        plugin.getCacheManager().getProfileCache().put(newOwnerId, profile);
        profileByIdMap.put(profile.getProfileId(), profile);

        // Delete old profile from DB, save new
        plugin.getDatabaseManager().getProfileDao().deleteProfile(oldOwnerId)
            .thenRun(() -> {
                plugin.getDatabaseManager().getProfileDao().saveProfile(profile)
                    .thenRun(() -> {
                        if (plugin.getRedisManager() != null) {
                            plugin.getRedisManager().publishUpdate("INVALIDATE_PROFILE", oldOwnerId);
                            plugin.getRedisManager().publishUpdate("INVALIDATE_PROFILE", newOwnerId);
                        }
                    })
                    .exceptionally(throwable -> {
                        plugin.getLogger().severe("Failed to save transferred profile for " + newOwnerId + ": " + throwable.getMessage());
                        throwable.printStackTrace();
                        return null;
                    });
            })
            .exceptionally(throwable -> {
                plugin.getLogger().severe("Failed to delete old profile for " + oldOwnerId + ": " + throwable.getMessage());
                throwable.printStackTrace();
                return null;
            });

        plugin.getVisualizationManager().invalidateCache(oldOwnerId);
        plugin.getVisualizationManager().invalidateCache(newOwnerId);
        plugin.getHookManager().refreshMapHooks();
        if (plugin.getLocatorBarManager() != null) {
            plugin.getLocatorBarManager().refreshClaim(profile);
        }
        return true;
    }

    /**
     * Transfer ownership of an arbitrary claim profile to a new owner.
     *
     * <p>Unlike {@link #transferOwnership(UUID, UUID)}, this variant does
     * <em>not</em> require the new owner to be profile-less. The claim
     * profile is simply re-pointed at the new owner UUID. This is the
     * right primitive for a marketplace / auction flow where the buyer
     * may already have their own profile.</p>
     *
     * <p>Behavior:</p>
     * <ul>
     *   <li>If the new owner already has a profile, the new claim is
     *       <em>merged into</em> the buyer's existing profile: ownership
     *       of the transferred profile's chunks is moved to the buyer's
     *       existing profile, and the seller's empty profile is dropped.
     *       This is the friendliest behavior for a marketplace because
     *       buyers don't lose their own claim when purchasing a second
     *       one.</li>
     *   <li>If the new owner has no profile, the transferred profile
     *       is simply re-keyed to them.</li>
     * </ul>
     *
     * @param profileId  the claim profile ID to transfer
     * @param newOwnerId the player who should end up owning the claim
     * @return true on success, false if the profile doesn't exist
     */
    public boolean transferClaimProfile(UUID profileId, UUID newOwnerId) {
        ClaimProfile source = getProfileById(profileId);
        if (source == null) return false;
        if (newOwnerId.equals(source.getOwnerId())) return true; // no-op

        ClaimProfile buyerProfile = getProfile(newOwnerId);

        UUID originalOwnerId = source.getOwnerId();

        if (buyerProfile != null) {
            for (ChunkPosition c : new java.util.ArrayList<>(source.getOwnedChunks())) {
                source.removeChunk(c);
                buyerProfile.addChunk(c);
                chunkToProfileMap.put(c, buyerProfile);
            }
            UUID sourceOwner = source.getOwnerId();
            plugin.getCacheManager().getProfileCache().invalidate(sourceOwner);
            profileByIdMap.remove(source.getProfileId());
            plugin.getCacheManager().getProfileCache().put(buyerProfile.getOwnerId(), buyerProfile);
            profileByIdMap.put(buyerProfile.getProfileId(), buyerProfile);
            plugin.getDatabaseManager().getProfileDao().saveProfile(buyerProfile);
            plugin.getDatabaseManager().getProfileDao().deleteProfile(sourceOwner);
            publishInvalidate(sourceOwner);
            publishInvalidate(buyerProfile.getOwnerId());
        } else {
            UUID oldOwnerId = source.getOwnerId();
            plugin.getCacheManager().getProfileCache().invalidate(oldOwnerId);
            source.setOwnerId(newOwnerId);
            plugin.getCacheManager().getProfileCache().put(newOwnerId, source);
            profileByIdMap.put(source.getProfileId(), source);
            plugin.getDatabaseManager().getProfileDao().saveProfile(source);
            publishInvalidate(oldOwnerId);
            publishInvalidate(newOwnerId);
        }

        Bukkit.getPluginManager().callEvent(
                new org.ayosynk.landClaimPlugin.api.event.ClaimTransferEvent(source, originalOwnerId, newOwnerId));

        plugin.getVisualizationManager().invalidateCache(newOwnerId);
        plugin.getHookManager().refreshMapHooks();
        if (plugin.getLocatorBarManager() != null) {
            plugin.getLocatorBarManager().refreshClaim(buyerProfile != null ? buyerProfile : source);
        }
        return true;
    }

    private void publishInvalidate(UUID ownerId) {
        if (plugin.getRedisManager() != null && ownerId != null) {
            plugin.getRedisManager().publishUpdate("INVALIDATE_PROFILE", ownerId);
        }
    }

    /**
     * Fully unclaim every chunk in a profile by its profile ID. Used
     * by addons (e.g. tax auto-unclaim) that need to wipe a claim
     * without knowing the owner UUID.
     *
     * @return the number of chunks that were unclaimed (0 if profile not found)
     */
    public int unclaimAllById(UUID profileId) {
        return deleteProfile(profileId, org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent.DeleteReason.SYSTEM);
    }

    // ========== Internal helpers ==========

    public void saveAndSync(ClaimProfile profile) {
        plugin.getDatabaseManager().getProfileDao().saveProfile(profile)
            .thenRun(() -> {
                if (plugin.getRedisManager() != null) {
                    plugin.getRedisManager().publishUpdate("INVALIDATE_PROFILE", profile.getProfileId());
                }
            })
            .exceptionally(throwable -> {
                plugin.getLogger().severe("Failed to save profile for " + profile.getProfileId() + ": " + throwable.getMessage());
                throwable.printStackTrace();
                return null;
            });
    }

    private boolean isTooCloseToOtherProfile(String worldName, ChunkPosition pos, UUID playerId, int minGap) {
        for (int dx = -minGap; dx <= minGap; dx++) {
            for (int dz = -minGap; dz <= minGap; dz++) {
                if (dx == 0 && dz == 0)
                    continue;
                ChunkPosition neighbor = new ChunkPosition(worldName, pos.x() + dx, pos.z() + dz);
                ClaimProfile profile = getProfileAt(neighbor);
                if (profile != null && !profile.getProfileId().equals(playerId)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isTooCloseToWorldGuardRegion(ChunkPosition pos, int gap) {
        if (!plugin.getHookManager().isWorldGuardEnabled())
            return false;

        return org.ayosynk.landClaimPlugin.hooks.wg.WorldGuardHook.isTooCloseToWorldGuardRegion(pos, gap);
    }

    private boolean isConnectedToOwnChunks(ChunkPosition pos, ClaimProfile profile) {
        if (profile.getOwnedChunks().isEmpty())
            return false;

        boolean allowDiagonals = configManager.allowDiagonalConnections();
        for (ChunkPosition neighbor : pos.getNeighbors(allowDiagonals)) {
            if (profile.ownsChunk(neighbor)) {
                return true;
            }
        }
        return false;
    }

    public int getClaimLimit(Player player) {
        return getClaimLimit(player.getUniqueId(), player);
    }

    public int getClaimLimit(UUID playerId) {
        return getClaimLimit(playerId, Bukkit.getPlayer(playerId));
    }

    private int getClaimLimit(UUID playerId, Player player) {
        int limit = configManager.getPluginConfig().limits.chunkClaimLimit;
        
        if (player != null) {
            if (player.hasPermission("landclaim.admin"))
                return Integer.MAX_VALUE;

            for (org.bukkit.permissions.PermissionAttachmentInfo permInfo : player.getEffectivePermissions()) {
                String perm = permInfo.getPermission();
                if (perm.startsWith("landclaim.limit.")) {
                    try {
                        int amount = Integer.parseInt(perm.substring(16)); // length of "landclaim.limit."
                        if (amount > limit) {
                            limit = amount;
                        }
                    } catch (NumberFormatException ignored) {}
                }
            }
        }

        org.ayosynk.landClaimPlugin.models.ClaimPlayer cp = plugin.getCacheManager().getPlayerCache()
                .getIfPresent(playerId);
        if (cp != null) {
            limit += cp.getBonusClaimBlocks();
        } else {
            org.ayosynk.landClaimPlugin.models.ClaimPlayer dbCp = null;
            try {
                dbCp = plugin.getDatabaseManager().getPlayerDao().getPlayer(playerId).join();
            } catch (Exception ignored) {}
            if (dbCp != null) {
                limit += dbCp.getBonusClaimBlocks();
            }
        }
        return limit;
    }
}
