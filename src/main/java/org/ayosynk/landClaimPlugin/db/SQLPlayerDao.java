package org.ayosynk.landClaimPlugin.db;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.models.ClaimPlayer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class SQLPlayerDao implements PlayerDao {

    private final LandClaimPlugin plugin;
    private final DatabaseManager dbManager;

    public SQLPlayerDao(LandClaimPlugin plugin, DatabaseManager dbManager) {
        this.plugin = plugin;
        this.dbManager = dbManager;
    }

    @Override
    public void createTables() {
        String tablePrefix = plugin.getConfigManager().getPluginConfig().database.tablePrefix;
        String sql = "CREATE TABLE IF NOT EXISTS " + tablePrefix + "players (" +
                "uuid VARCHAR(36) PRIMARY KEY," +
                "auto_claim BOOLEAN NOT NULL DEFAULT 0," +
                "auto_unclaim BOOLEAN NOT NULL DEFAULT 0," +
                "visualization_mode VARCHAR(32) NOT NULL DEFAULT 'DEFAULT'," +
                "bonus_blocks INT NOT NULL DEFAULT 0," +
                "active_profile_id VARCHAR(36) NULL," +
                "decay_exempt BOOLEAN NOT NULL DEFAULT 0," +
                "last_known_name VARCHAR(32) NULL," +
                "last_seen_at BIGINT NOT NULL DEFAULT 0)";

        try (Connection conn = dbManager.getDatabase().getConnection();
                PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to create players table.");
            e.printStackTrace();
        }

        String[] alters = {
                "ALTER TABLE " + tablePrefix + "players ADD COLUMN active_profile_id VARCHAR(36) NULL",
                "ALTER TABLE " + tablePrefix + "players ADD COLUMN decay_exempt BOOLEAN NOT NULL DEFAULT 0",
                "ALTER TABLE " + tablePrefix + "players ADD COLUMN last_known_name VARCHAR(32) NULL",
                "ALTER TABLE " + tablePrefix + "players ADD COLUMN last_seen_at BIGINT NOT NULL DEFAULT 0"
        };
        for (String alter : alters) {
            try (Connection conn = dbManager.getDatabase().getConnection();
                    PreparedStatement stmt = conn.prepareStatement(alter)) {
                stmt.executeUpdate();
            } catch (SQLException ignored) {
                // Column likely already exists
            }
        }
    }

    @Override
    public CompletableFuture<Void> savePlayer(ClaimPlayer player) {
        return CompletableFuture.runAsync(() -> {
            String tablePrefix = plugin.getConfigManager().getPluginConfig().database.tablePrefix;
            String sql = plugin.getConfigManager().getPluginConfig().database.type.equalsIgnoreCase("SQLITE")
                    ? "INSERT OR REPLACE INTO " + tablePrefix
                            + "players (uuid, auto_claim, auto_unclaim, visualization_mode, bonus_blocks, active_profile_id, decay_exempt, last_known_name, last_seen_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)"
                    : "INSERT INTO " + tablePrefix
                            + "players (uuid, auto_claim, auto_unclaim, visualization_mode, bonus_blocks, active_profile_id, decay_exempt, last_known_name, last_seen_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) "
                            +
                            "ON DUPLICATE KEY UPDATE auto_claim=VALUES(auto_claim), auto_unclaim=VALUES(auto_unclaim), visualization_mode=VALUES(visualization_mode), bonus_blocks=VALUES(bonus_blocks), active_profile_id=VALUES(active_profile_id), decay_exempt=VALUES(decay_exempt), last_known_name=VALUES(last_known_name), last_seen_at=VALUES(last_seen_at)";

            try (Connection conn = dbManager.getDatabase().getConnection();
                    PreparedStatement stmt = conn.prepareStatement(sql)) {

                stmt.setString(1, player.getUniqueId().toString());
                stmt.setBoolean(2, player.isAutoClaim());
                stmt.setBoolean(3, player.isAutoUnclaim());
                stmt.setString(4, player.getVisualizationMode());
                stmt.setInt(5, player.getBonusClaimBlocks());
                stmt.setString(6, player.getActiveProfileId() != null ? player.getActiveProfileId().toString() : null);
                stmt.setBoolean(7, player.isDecayExempt());
                stmt.setString(8, player.getLastKnownName());
                stmt.setLong(9, player.getLastSeenAt());

                stmt.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to save player " + player.getUniqueId());
                e.printStackTrace();
            }
        });
    }

    @Override
    public CompletableFuture<ClaimPlayer> getPlayer(UUID playerId) {
        return CompletableFuture.supplyAsync(() -> {
            String tablePrefix = plugin.getConfigManager().getPluginConfig().database.tablePrefix;
            String sql = "SELECT * FROM " + tablePrefix + "players WHERE uuid = ?";

            try (Connection conn = dbManager.getDatabase().getConnection();
                    PreparedStatement stmt = conn.prepareStatement(sql)) {

                stmt.setString(1, playerId.toString());
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        ClaimPlayer player = new ClaimPlayer(playerId);
                        player.setAutoClaim(rs.getBoolean("auto_claim"));
                        player.setAutoUnclaim(rs.getBoolean("auto_unclaim"));
                        player.setVisualizationMode(rs.getString("visualization_mode"));
                        player.setBonusClaimBlocks(rs.getInt("bonus_blocks"));
                        
                        String activeIdStr = rs.getString("active_profile_id");
                        if (activeIdStr != null && !activeIdStr.isEmpty()) {
                            try {
                                player.setActiveProfileId(UUID.fromString(activeIdStr));
                            } catch (IllegalArgumentException ignored) {}
                        }
                        player.setDecayExempt(rs.getBoolean("decay_exempt"));
                        player.setLastKnownName(rs.getString("last_known_name"));
                        player.setLastSeenAt(rs.getLong("last_seen_at"));
                        return player;
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to load player " + playerId);
                e.printStackTrace();
            }
            // Return default player if not found
            return new ClaimPlayer(playerId);
        });
    }

    @Override
    public CompletableFuture<java.util.List<UUID>> getExemptPlayerIds() {
        return CompletableFuture.supplyAsync(() -> {
            String tablePrefix = plugin.getConfigManager().getPluginConfig().database.tablePrefix;
            String sql = "SELECT uuid FROM " + tablePrefix + "players WHERE decay_exempt = 1";
            java.util.List<UUID> list = new java.util.ArrayList<>();
            try (Connection conn = dbManager.getDatabase().getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql);
                 ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    try {
                        list.add(UUID.fromString(rs.getString("uuid")));
                    } catch (IllegalArgumentException ignored) {}
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to load decay exempt players");
                e.printStackTrace();
            }
            return list;
        });
    }
}
