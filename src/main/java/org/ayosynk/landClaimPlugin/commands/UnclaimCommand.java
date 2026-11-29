package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.configuration.PluginMeta;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.gui.dialog.ClaimDialogs;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.util.FoliaScheduler;
import org.bukkit.Chunk;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * Handles: /unclaim (/uc), /unclaim auto, /unclaim radius <1-5>, /unclaim all,
 * /unclaim all confirm, /unclaim confirm.
 */
public final class UnclaimCommand {

    private UnclaimCommand() {
    }

    public static void registerTopLevel(Commands registrar, PluginMeta pluginMeta) {
        LiteralArgumentBuilder<CommandSourceStack> unclaimRoot = Commands.literal("unclaim")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.unclaim",
                        UnclaimCommand::unclaimCurrentChunk))
                .then(Commands.literal("auto")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.unclaim",
                                (plugin, player) -> plugin.getCommandHandler().toggleAutoUnclaim(player))))
                .then(Commands.literal("radius")
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 5))
                                .executes(ctx -> {
                                    int radius = IntegerArgumentType.getInteger(ctx, "radius");
                                    return CommandHandler.runPlayer(ctx, "landclaim.unclaim", (plugin, player) ->
                                            FoliaScheduler.runForPlayer(plugin, player, () -> {
                                                Chunk chunk = player.getLocation().getChunk();
                                                plugin.getClaimManager().unclaimRadius(player, chunk, radius);
                                            }));
                                })))
                .then(Commands.literal("all")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.unclaim",
                                UnclaimCommand::promptUnclaimAll))
                        .then(Commands.literal("confirm")
                                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.unclaim",
                                        (plugin, player) -> FoliaScheduler.runForPlayer(plugin, player,
                                                () -> performUnclaimAll(plugin, player))))))
                .then(Commands.literal("confirm")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.unclaim",
                                (plugin, player) -> FoliaScheduler.runForPlayer(plugin, player,
                                        () -> performUnclaimAll(plugin, player)))));

        registrar.register(pluginMeta, unclaimRoot.build(),
                "Unclaim claimed chunks",
                List.of("uc"));
    }

    private static void promptUnclaimAll(LandClaimPlugin plugin, Player player) {
        ConfigManager cm = plugin.getConfigManager();
        ClaimDialogs.confirm(
                plugin,
                player,
                cm.getRawTemplate("gui.confirm-abandon-all"),
                cm.getRawTemplate("bedrock.geyser-unclaim-all-content"),
                () -> performUnclaimAll(plugin, player),
                () -> player.sendMessage(cm.getMessage("gui.operation-cancelled")));
    }

    static void performUnclaimAll(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(cm.getMessage("no-profile"));
            return;
        }
        if (!profile.isOwner(player.getUniqueId())) {
            player.sendMessage(cm.getMessage("not-owner"));
            return;
        }
        if (claimManager.isClaimLocked(player, profile)) {
            return;
        }
        int chunks = claimManager.abandonProfile(profile.getProfileId());
        player.sendMessage(cm.getMessage("profile-abandoned", "<chunks>", String.valueOf(chunks)));
        plugin.getVisualizationManager().invalidateCache(profile.getProfileId());
        plugin.getHookManager().refreshMapHooks();
        plugin.getListenerManager().getEventListener().updatePlayerClaimCache(player);
    }

    private static void unclaimCurrentChunk(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        FoliaScheduler.runForPlayer(plugin, player, () -> {
            Chunk chunk = player.getLocation().getChunk();
            ChunkPosition pos = new ChunkPosition(chunk);

            ClaimProfile profile = claimManager.getProfileAt(pos);
            if (profile == null) {
                player.sendMessage(cm.getMessage("not-in-claim"));
                return;
            }
            if (!profile.isOwner(player.getUniqueId())) {
                player.sendMessage(cm.getMessage("not-owner"));
                return;
            }
            if (claimManager.isClaimLocked(player, profile)) {
                return;
            }
            if (claimManager.unclaimChunk(chunk, player.getUniqueId(),
                    org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent.DeleteReason.PLAYER_ABANDON)) {
                int count = profile.getOwnedChunks().size();
                int limit = claimManager.getClaimLimit(player);
                player.sendMessage(cm.getMessage("chunk-unclaimed",
                        "<chunks>", String.valueOf(count),
                        "<limit>", String.valueOf(limit)));
                plugin.getVisualizationManager().showTemporary(player);
                plugin.getListenerManager().getEventListener().updatePlayerClaimCache(player);
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.8f);
            }
        });
    }
}
