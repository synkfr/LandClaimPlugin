package org.ayosynk.landClaimPlugin.util;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Direct non-reflective scheduler facade targeting Paper and Folia 1.21.6+
 * {@code GlobalRegionScheduler}, {@code RegionScheduler}, {@code EntityScheduler},
 * and {@code AsyncScheduler} APIs uniformly.
 */
public final class FoliaScheduler {

    private static final boolean IS_FOLIA = detectFolia();

    private FoliaScheduler() {
    }

    /** Returns {@code true} when running under Folia's regionized server runtime. */
    public static boolean isFolia() {
        return IS_FOLIA;
    }

    public static void runTask(Plugin plugin, Runnable runnable) {
        if (!IS_FOLIA && Bukkit.isPrimaryThread()) {
            runnable.run();
            return;
        }
        Bukkit.getGlobalRegionScheduler().execute(plugin, runnable);
    }

    public static void runTaskLater(Plugin plugin, Runnable runnable, long delayTicks) {
        long safeDelay = Math.max(1L, delayTicks);
        Bukkit.getGlobalRegionScheduler().runDelayed(plugin, task -> runnable.run(), safeDelay);
    }

    public static void runAsync(Plugin plugin, Runnable runnable) {
        Bukkit.getAsyncScheduler().runNow(plugin, task -> runnable.run());
    }

    public static void runAsyncLater(Plugin plugin, Runnable runnable, long delayTicks) {
        long delayMs = Math.max(1L, delayTicks) * 50L;
        Bukkit.getAsyncScheduler().runDelayed(plugin, task -> runnable.run(), delayMs, TimeUnit.MILLISECONDS);
    }

    public static ScheduledHandle runTaskTimer(Plugin plugin, Runnable runnable, long delayTicks, long periodTicks) {
        long safeDelay = Math.max(1L, delayTicks);
        long safePeriod = Math.max(1L, periodTicks);
        ScheduledTask task = Bukkit.getGlobalRegionScheduler()
                .runAtFixedRate(plugin, t -> runnable.run(), safeDelay, safePeriod);
        return new ScheduledHandle(task);
    }

    /**
     * Schedules a global tick that dispatches per-player work onto each online player's
     * owning region thread (Folia) or main thread (Paper).
     */
    public static ScheduledHandle runPlayerTaskTimer(Plugin plugin, Consumer<Player> perPlayer, long delayTicks,
            long periodTicks) {
        long safeDelay = Math.max(1L, delayTicks);
        long safePeriod = Math.max(1L, periodTicks);
        ScheduledTask task = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, t -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.getScheduler().run(plugin, inner -> perPlayer.accept(player), null);
            }
        }, safeDelay, safePeriod);
        return new ScheduledHandle(task);
    }

    public static ScheduledHandle runPerPlayerTimer(Plugin plugin, Player target, Runnable runnable,
            long delayTicks, long periodTicks) {
        long safeDelay = Math.max(1L, delayTicks);
        long safePeriod = Math.max(1L, periodTicks);
        ScheduledTask task = target.getScheduler().runAtFixedRate(plugin, t -> {
            if (target.isOnline()) {
                runnable.run();
            }
        }, null, safeDelay, safePeriod);
        return new ScheduledHandle(task);
    }

    public static void runAtLocation(Plugin plugin, Location location, Runnable runnable) {
        if (!IS_FOLIA && Bukkit.isPrimaryThread()) {
            runnable.run();
            return;
        }
        Bukkit.getRegionScheduler().execute(plugin, location, runnable);
    }

    public static void runAtLocationLater(Plugin plugin, Location location, Runnable runnable, long delayTicks) {
        long safeDelay = Math.max(1L, delayTicks);
        Bukkit.getRegionScheduler().runDelayed(plugin, location, t -> runnable.run(), safeDelay);
    }

    public static void runForEntity(Plugin plugin, Entity entity, Runnable runnable) {
        if (entity == null) {
            runTask(plugin, runnable);
            return;
        }
        if (!IS_FOLIA && Bukkit.isPrimaryThread()) {
            runnable.run();
            return;
        }
        entity.getScheduler().run(plugin, t -> runnable.run(), null);
    }

    public static void runForPlayer(Plugin plugin, Player player, Runnable runnable) {
        if (player == null) {
            runTask(plugin, runnable);
            return;
        }
        runForEntity(plugin, player, runnable);
    }

    public static void runForPlayerLater(Plugin plugin, Player player, Runnable runnable, long delayTicks) {
        if (player == null) {
            runTaskLater(plugin, runnable, delayTicks);
            return;
        }
        long safeDelay = Math.max(1L, delayTicks);
        player.getScheduler().runDelayed(plugin, t -> runnable.run(), null, safeDelay);
    }

    public static void openInventory(Plugin plugin, Player player, Inventory inventory) {
        runForPlayer(plugin, player, () -> player.openInventory(inventory));
    }

    private static boolean detectFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    public static final class ScheduledHandle {
        private final ScheduledTask task;
        private boolean cancelled = false;

        ScheduledHandle(ScheduledTask task) {
            this.task = task;
        }

        public void cancel() {
            if (cancelled || task == null) {
                return;
            }
            cancelled = true;
            task.cancel();
        }
    }
}
