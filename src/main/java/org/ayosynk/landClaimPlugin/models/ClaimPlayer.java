package org.ayosynk.landClaimPlugin.models;

import java.util.UUID;

public class ClaimPlayer {

    private final UUID uniqueId;
    private boolean autoClaim;
    private boolean autoUnclaim;
    private String visualizationMode;
    private int bonusClaimBlocks;
    private UUID activeProfileId;
    private boolean decayExempt;
    private String lastKnownName;
    private long lastSeenAt;

    public ClaimPlayer(UUID uniqueId) {
        this.uniqueId = uniqueId;
        this.autoClaim = false;
        this.autoUnclaim = false;
        this.visualizationMode = "DEFAULT";
        this.bonusClaimBlocks = 0;
        this.activeProfileId = null;
        this.decayExempt = false;
        this.lastKnownName = null;
        this.lastSeenAt = 0L;
    }

    public UUID getUniqueId() {
        return uniqueId;
    }

    public boolean isAutoClaim() {
        return autoClaim;
    }

    public void setAutoClaim(boolean autoClaim) {
        this.autoClaim = autoClaim;
    }

    public boolean isAutoUnclaim() {
        return autoUnclaim;
    }

    public void setAutoUnclaim(boolean autoUnclaim) {
        this.autoUnclaim = autoUnclaim;
    }

    public String getVisualizationMode() {
        return visualizationMode;
    }

    public void setVisualizationMode(String visualizationMode) {
        this.visualizationMode = visualizationMode;
    }

    public int getBonusClaimBlocks() {
        return bonusClaimBlocks;
    }

    public void setBonusClaimBlocks(int bonusClaimBlocks) {
        this.bonusClaimBlocks = bonusClaimBlocks;
    }

    public UUID getActiveProfileId() {
        return activeProfileId;
    }

    public void setActiveProfileId(UUID activeProfileId) {
        this.activeProfileId = activeProfileId;
    }

    public boolean isDecayExempt() {
        return decayExempt;
    }

    public void setDecayExempt(boolean decayExempt) {
        this.decayExempt = decayExempt;
    }

    public String getLastKnownName() {
        return lastKnownName;
    }

    public void setLastKnownName(String lastKnownName) {
        this.lastKnownName = lastKnownName;
    }

    public long getLastSeenAt() {
        return lastSeenAt;
    }

    public void setLastSeenAt(long lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }
}
