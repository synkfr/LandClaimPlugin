package org.ayosynk.landClaimPlugin.managers;

import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.config.PluginConfig;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.JedisPubSub;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class RedisManager {

    private final LandClaimPlugin plugin;
    private JedisPool jedisPool;
    private JedisPubSub pubSub;
    private static final int MAX_RECONNECT_ATTEMPTS = 5;
    // Tags our own messages: Redis echoes every publish back to the publisher's subscriber.
    private final String serverId = UUID.randomUUID().toString();
    private int reconnectAttempts = 0;

    public RedisManager(LandClaimPlugin plugin) {
        this.plugin = plugin;
    }

    public void init() {
        PluginConfig.RedisConfig config = plugin.getConfigManager().getPluginConfig().redis;
        if (!config.enabled) {
            return;
        }

        JedisPoolConfig poolConfig = new JedisPoolConfig();
        poolConfig.setMaxTotal(10);

        if (config.password != null && !config.password.trim().isEmpty()) {
            this.jedisPool = new JedisPool(poolConfig, config.host, config.port, 2000, config.password);
        } else {
            this.jedisPool = new JedisPool(poolConfig, config.host, config.port, 2000);
        }

        plugin.getLogger().info("Connecting to Redis...");
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.ping();
            plugin.getLogger().info("Successfully connected to Redis.");
        } catch (Exception e) {
            plugin.getLogger().severe("Failed to connect to Redis: " + e.getMessage());
            e.printStackTrace();
            return;
        }

        startSubscriber();
    }

    private void startSubscriber() {
        PluginConfig.RedisConfig config = plugin.getConfigManager().getPluginConfig().redis;

        if (reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
            plugin.getLogger().severe("Redis reconnection attempts exceeded (" + MAX_RECONNECT_ATTEMPTS + "). Giving up. Redis cross-server sync disabled.");
            return;
        }

        this.pubSub = new JedisPubSub() {
            @Override
            public void onMessage(String channel, String message) {
                if (channel.equals(config.channel)) {
                    handleMessage(message);
                }
            }
        };

        CompletableFuture.runAsync(() -> {
            try (Jedis jedis = jedisPool.getResource()) {
                reconnectAttempts = 0; // Reset on successful connection
                jedis.subscribe(pubSub, config.channel);
            } catch (Exception e) {
                if (!jedisPool.isClosed()) {
                    reconnectAttempts++;
                    plugin.getLogger().warning("Redis subscriber disconnected (attempt " + reconnectAttempts + "/" + MAX_RECONNECT_ATTEMPTS + "). Attempting to restart...");
                    plugin.getServer().getAsyncScheduler().runDelayed(
                            plugin,
                            task -> startSubscriber(),
                            5,
                            java.util.concurrent.TimeUnit.SECONDS);
                }
            }
        });
    }

    private void handleMessage(String message) {
        String[] parts = message.split(":", 3);
        if (parts.length != 3 || parts[0].equals(serverId))
            return;

        String action = parts[1];
        String targetIdStr = parts[2];

        try {
            UUID targetId = UUID.fromString(targetIdStr);
            CacheManager cache = plugin.getCacheManager();

            switch (action) {
                case "INVALIDATE_PLAYER":
                    cache.getPlayerCache().invalidate(targetId);
                    break;
                case "INVALIDATE_PROFILE":
                    ClaimManager claimManager = plugin.getClaimManager();
                    if (claimManager == null) break;
                    // Reload, never just drop: the cache is the only copy the protection checks read.
                    plugin.getDatabaseManager().getProfileDao().getProfile(targetId).thenAccept(fresh -> {
                        claimManager.removeAllChunksForProfile(targetId);
                        cache.getProfileCache().invalidate(targetId);
                        if (fresh != null) claimManager.indexLoadedProfile(fresh);
                    }).exceptionally(t -> {
                        plugin.getLogger().warning("Redis reload of profile " + targetId + " failed; keeping the local copy: " + t.getMessage());
                        return null;
                    });
                    break;
            }
        } catch (IllegalArgumentException e) {
            // Ignore invalid UUIDs
        }
    }

    public void publishUpdate(String action, UUID targetId) {
        if (jedisPool == null || jedisPool.isClosed())
            return;

        CompletableFuture.runAsync(() -> {
            try (Jedis jedis = jedisPool.getResource()) {
                String channel = plugin.getConfigManager().getPluginConfig().redis.channel;
                jedis.publish(channel, serverId + ":" + action + ":" + targetId);
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to publish Redis update: " + e.getMessage());
            }
        });
    }

    public void shutdown() {
        if (pubSub != null) {
            pubSub.unsubscribe();
        }
        if (jedisPool != null && !jedisPool.isClosed()) {
            jedisPool.close();
            plugin.getLogger().info("Redis connection closed.");
        }
    }
}
