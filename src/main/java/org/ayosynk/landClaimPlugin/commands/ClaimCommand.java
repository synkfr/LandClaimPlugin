package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.gui.*;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.managers.PermissionResolver;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimPlayer;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.models.Role;
import org.ayosynk.landClaimPlugin.models.Warp;
import org.ayosynk.landClaimPlugin.util.FoliaScheduler;
import org.ayosynk.landClaimPlugin.util.PlayerLookup;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Handles core {@code /claim} subcommands under Paper Brigadier.
 */
public class ClaimCommand implements LandClaimCommand {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9 ]{3,32}$");
    private static final Pattern HEX_PATTERN = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private static final List<String> WARP_VISIBILITY = List.of("public", "private");
    private static final List<String> PVP_STATES = List.of("on", "off");
    private static final List<String> COLOR_NAMES = List.of(
            "red", "blue", "green", "yellow", "orange", "purple", "cyan", "pink",
            "lime", "white", "black", "gray", "brown", "magenta", "light_blue", "light_gray", "#");

    private static final Map<String, String> NAMED_COLORS = Map.ofEntries(
            Map.entry("black", "#1D1D21"),
            Map.entry("blue", "#3C44AA"),
            Map.entry("brown", "#835432"),
            Map.entry("cyan", "#169C9C"),
            Map.entry("gray", "#474F52"),
            Map.entry("grey", "#474F52"),
            Map.entry("green", "#5E7C16"),
            Map.entry("light_blue", "#3AB3DA"),
            Map.entry("lightblue", "#3AB3DA"),
            Map.entry("lime", "#80C71F"),
            Map.entry("light_gray", "#9D9D97"),
            Map.entry("lightgray", "#9D9D97"),
            Map.entry("light_grey", "#9D9D97"),
            Map.entry("lightgrey", "#9D9D97"),
            Map.entry("magenta", "#C74EBD"),
            Map.entry("orange", "#F9801D"),
            Map.entry("pink", "#F38BAA"),
            Map.entry("purple", "#8932B8"),
            Map.entry("red", "#B02E26"),
            Map.entry("white", "#F9FFFE"),
            Map.entry("yellow", "#FED83D"));

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        // /claim (root)
        claimRoot.executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.claim", this::claimCurrentChunk));

        // /claim radius <1-5>
        claimRoot.then(Commands.literal("radius")
                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 5))
                        .executes(ctx -> {
                            int radius = IntegerArgumentType.getInteger(ctx, "radius");
                            return CommandHandler.runPlayer(ctx, "landclaim.claim", (plugin, player) ->
                                    FoliaScheduler.runForPlayer(plugin, player, () ->
                                            plugin.getClaimManager().claimRadius(player, player.getLocation().getChunk(), radius)));
                        })));

        // /claim auto
        claimRoot.then(Commands.literal("auto")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.auto",
                        (plugin, player) -> plugin.getCommandHandler().toggleAutoClaim(player))));

        // /claim visible
        claimRoot.then(Commands.literal("visible")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.visible", this::toggleVisibility)));

        // /claim notify & /claim chatnotify
        claimRoot.then(Commands.literal("notify")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.notify", this::toggleChatNotify)));
        claimRoot.then(Commands.literal("chatnotify")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.notify", this::toggleChatNotify)));

        // /claim toggle <mode> & /claim visualization <mode>
        claimRoot.then(Commands.literal("toggle")
                .then(Commands.argument("mode", StringArgumentType.word())
                        .suggests(VisualizationModeSuggestions.modes())
                        .executes(ctx -> {
                            String mode = StringArgumentType.getString(ctx, "mode");
                            return CommandHandler.runPlayer(ctx, "landclaim.toggle",
                                    (plugin, player) -> toggleVisualizationMode(plugin, player, mode));
                        })));

        claimRoot.then(Commands.literal("visualization")
                .then(Commands.argument("mode", StringArgumentType.word())
                        .suggests(VisualizationModeSuggestions.modes())
                        .executes(ctx -> {
                            String mode = StringArgumentType.getString(ctx, "mode");
                            return CommandHandler.runPlayer(ctx, "landclaim.toggle",
                                    (plugin, player) -> toggleVisualizationMode(plugin, player, mode));
                        })));

        // /claim create <name>
        claimRoot.then(Commands.literal("create")
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            return CommandHandler.runPlayer(ctx, "landclaim.create", (plugin, player) ->
                                    FoliaScheduler.runForPlayer(plugin, player, () -> createProfile(plugin, player, name)));
                        })));

        // /claim menu [+ subcommands]
        claimRoot.then(Commands.literal("menu")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.menu", this::openMainMenu))
                .then(Commands.literal("settings")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null, (plugin, player) -> {
                            ClaimProfile profile = resolveProfileForMenu(plugin, player);
                            if (profile == null || !checkMenuPermission(plugin, player, profile, "MANAGE_SETTINGS")) return;
                            FoliaScheduler.runForPlayer(plugin, player, () -> ClaimSettingsGUI.open(player, profile, plugin));
                        })))
                .then(Commands.literal("members")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null, (plugin, player) -> {
                            ClaimProfile profile = resolveProfileForMenu(plugin, player);
                            if (profile == null || !checkMenuPermission(plugin, player, profile, "MANAGE_MEMBERS")) return;
                            FoliaScheduler.runForPlayer(plugin, player, () -> MemberManagementGUI.open(player, profile, plugin));
                        })))
                .then(Commands.literal("roles")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null, (plugin, player) -> {
                            ClaimProfile profile = resolveProfileForMenu(plugin, player);
                            if (profile == null || !checkMenuPermission(plugin, player, profile, "MANAGE_ROLES")) return;
                            FoliaScheduler.runForPlayer(plugin, player, () -> RoleManagementGUI.open(player, profile, plugin));
                        })))
                .then(Commands.literal("trusted")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null, (plugin, player) -> {
                            ClaimProfile profile = resolveProfileForMenu(plugin, player);
                            if (profile == null || !checkMenuPermission(plugin, player, profile, "MANAGE_MEMBERS")) return;
                            FoliaScheduler.runForPlayer(plugin, player, () -> TrustManagementGUI.open(player, profile, plugin));
                        })))
                .then(Commands.literal("visitors")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null, (plugin, player) -> {
                            if (plugin.getConfigManager().isVisitorSettingsLocked()) {
                                player.sendMessage(plugin.getConfigManager().getMessage("visitor-settings-locked"));
                                return;
                            }
                            ClaimProfile profile = resolveProfileForMenu(plugin, player);
                            if (profile == null || !checkMenuPermission(plugin, player, profile, "MANAGE_SETTINGS")) return;
                            FoliaScheduler.runForPlayer(plugin, player, () -> VisitorSettingsGUI.open(player, profile, plugin));
                        })))
                .then(Commands.literal("allies")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null, (plugin, player) -> {
                            ClaimProfile profile = resolveProfileForMenu(plugin, player);
                            if (profile == null || !checkMenuPermission(plugin, player, profile, "MANAGE_SETTINGS")) return;
                            FoliaScheduler.runForPlayer(plugin, player, () -> AllyManagementGUI.open(player, profile, plugin));
                        })))
                .then(Commands.literal("map")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.minimap",
                                (plugin, player) -> plugin.getMinimapManager().giveOrOpenMinimap(player))))
                .then(Commands.literal("warps")
                        .executes(ctx -> CommandHandler.runPlayer(ctx, null, (plugin, player) -> {
                            ClaimProfile profile = resolveProfileForMenu(plugin, player);
                            if (profile == null) return;
                            FoliaScheduler.runForPlayer(plugin, player, () -> WarpManagementGUI.open(player, profile, plugin));
                        }))));

        // /claim settings
        claimRoot.then(Commands.literal("settings")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.menu", this::openMainMenu)));

        // /claim info
        claimRoot.then(Commands.literal("info")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.info", (plugin, player) ->
                        FoliaScheduler.runForPlayer(plugin, player, () -> sendClaimInfo(plugin, player)))));

        // /claim setwarp <name> [public|private]
        claimRoot.then(Commands.literal("setwarp")
                .then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            return CommandHandler.runPlayer(ctx, "landclaim.setwarp", (plugin, player) ->
                                    FoliaScheduler.runForPlayer(plugin, player, () -> setWarp(plugin, player, name, null)));
                        })
                        .then(Commands.argument("visibility", StringArgumentType.word())
                                .suggests(suggestFrom(WARP_VISIBILITY))
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    String visibility = StringArgumentType.getString(ctx, "visibility");
                                    return CommandHandler.runPlayer(ctx, "landclaim.setwarp", (plugin, player) ->
                                            FoliaScheduler.runForPlayer(plugin, player, () -> setWarp(plugin, player, name, visibility)));
                                }))));

        // /claim publicwarps
        claimRoot.then(Commands.literal("publicwarps")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.warp", (plugin, player) ->
                        FoliaScheduler.runForPlayer(plugin, player, () -> PublicWarpsGUI.open(player, plugin)))));

        // /claim delwarp <name>
        claimRoot.then(Commands.literal("delwarp")
                .then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            return CommandHandler.runPlayer(ctx, "landclaim.delwarp", (plugin, player) ->
                                    FoliaScheduler.runForPlayer(plugin, player, () -> delWarp(plugin, player, name)));
                        })));

        // /claim warp <target> [subName]
        claimRoot.then(Commands.literal("warp")
                .then(Commands.argument("target", StringArgumentType.word())
                        .executes(ctx -> {
                            String target = StringArgumentType.getString(ctx, "target");
                            return CommandHandler.runPlayer(ctx, "landclaim.warp", (plugin, player) ->
                                    FoliaScheduler.runForPlayer(plugin, player, () -> teleportToWarp(plugin, player, target, null)));
                        })
                        .then(Commands.argument("subName", StringArgumentType.word())
                                .executes(ctx -> {
                                    String target = StringArgumentType.getString(ctx, "target");
                                    String subName = StringArgumentType.getString(ctx, "subName");
                                    return CommandHandler.runPlayer(ctx, "landclaim.warp", (plugin, player) ->
                                            FoliaScheduler.runForPlayer(plugin, player, () -> teleportToWarp(plugin, player, target, subName)));
                                }))));

        // /claim warps
        claimRoot.then(Commands.literal("warps")
                .executes(ctx -> CommandHandler.runPlayer(ctx, null, (plugin, player) -> {
                    ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
                    if (profile == null) {
                        player.sendMessage(plugin.getConfigManager().getMessage("no-profile"));
                        return;
                    }
                    FoliaScheduler.runForPlayer(plugin, player, () -> WarpManagementGUI.open(player, profile, plugin));
                })));

        // /claim profiles
        claimRoot.then(Commands.literal("profiles")
                .executes(ctx -> CommandHandler.runPlayer(ctx, null, (plugin, player) -> {
                    if (!plugin.getConfigManager().isMultiProfilesEnabled()) {
                        player.sendMessage(plugin.getConfigManager().getMessage("multi-profiles-disabled"));
                        return;
                    }
                    FoliaScheduler.runForPlayer(plugin, player, () -> ProfileSelectorGUI.open(player, plugin));
                })));

        // /claim reload (Console + Player)
        claimRoot.then(Commands.literal("reload")
                .requires(src -> src.getSender().hasPermission("landclaim.admin"))
                .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin", (plugin, sender) -> {
                    plugin.reloadPlugin();
                    sender.sendMessage(plugin.getConfigManager().getMessage("reloaded"));
                })));

        // /claim pvp <on|off> [time_seconds]
        claimRoot.then(Commands.literal("pvp")
                .then(Commands.argument("state", StringArgumentType.word())
                        .suggests(suggestFrom(PVP_STATES))
                        .executes(ctx -> handlePvpCmd(ctx.getSource(), StringArgumentType.getString(ctx, "state"), null))
                        .then(Commands.argument("time", IntegerArgumentType.integer(1))
                                .executes(ctx -> handlePvpCmd(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "state"),
                                        IntegerArgumentType.getInteger(ctx, "time"))))));

        // /claim minimap & /claim map
        claimRoot.then(Commands.literal("minimap")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.minimap",
                        (plugin, player) -> plugin.getMinimapManager().giveOrOpenMinimap(player))));
        claimRoot.then(Commands.literal("map")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.minimap",
                        (plugin, player) -> plugin.getMinimapManager().giveOrOpenMinimap(player))));

        // /claim rename <name>
        claimRoot.then(Commands.literal("rename")
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            return CommandHandler.runPlayer(ctx, "landclaim.rename", (plugin, player) ->
                                    FoliaScheduler.runForPlayer(plugin, player, () -> renameClaim(plugin, player, name)));
                        })));

        // /claim color <color>
        claimRoot.then(Commands.literal("color")
                .then(Commands.argument("color", StringArgumentType.greedyString())
                        .suggests(suggestFrom(COLOR_NAMES))
                        .executes(ctx -> {
                            String color = StringArgumentType.getString(ctx, "color");
                            return CommandHandler.runPlayer(ctx, "landclaim.color", (plugin, player) ->
                                    FoliaScheduler.runForPlayer(plugin, player, () -> changeClaimColor(plugin, player, color)));
                        })));

        // /claim leave <name>
        claimRoot.then(Commands.literal("leave")
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .suggests(ClaimLeaveSuggestions.suggest())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            return CommandHandler.runPlayer(ctx, "landclaim.leave", (plugin, player) ->
                                    FoliaScheduler.runForPlayer(plugin, player, () -> leaveClaim(plugin, player, name)));
                        })));
    }

    private static SuggestionProvider<CommandSourceStack> suggestFrom(List<String> values) {
        return (ctx, builder) -> {
            String prefix = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (String v : values) {
                if (v.startsWith(prefix)) {
                    builder.suggest(v);
                }
            }
            return builder.buildFuture();
        };
    }

    private int handlePvpCmd(CommandSourceStack source, String state, Integer time) {
        LandClaimPlugin plugin = LandClaimPlugin.getInstance();
        if (plugin == null || !plugin.isEnabled() || !(source.getSender() instanceof Player player)) {
            return 0;
        }
        if (plugin.getCombatManager().isInCombat(player)) {
            player.sendMessage(plugin.getConfigManager().getMessage("in-combat"));
            return 0;
        }
        if (!GuiHelper.checkPermission(player, "landclaim.pvp", plugin)) {
            return 0;
        }
        if (plugin.getConfigManager().getPluginConfig().pvp.forceEnabled) {
            player.sendMessage(plugin.getConfigManager().getMessage("pvp-force-locked"));
            return 1;
        }
        togglePvp(plugin, player, state.equalsIgnoreCase("on"), time);
        return 1;
    }

    private void openMainMenu(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ChunkPosition pos = new ChunkPosition(player.getLocation());
        ClaimProfile profileAtLoc = claimManager.getProfileAt(pos);

        if (profileAtLoc != null && (profileAtLoc.isOwner(player.getUniqueId())
                || PermissionResolver.hasPermission(profileAtLoc, player.getUniqueId(), "ADMIN_MENU"))) {
            FoliaScheduler.runForPlayer(plugin, player, () -> MainMenuGUI.open(player, profileAtLoc, plugin));
            return;
        }
        ClaimProfile ownProfile = claimManager.getActiveProfile(player);
        if (ownProfile == null) {
            player.sendMessage(plugin.getConfigManager().getMessage("no-profile"));
            return;
        }
        FoliaScheduler.runForPlayer(plugin, player, () -> MainMenuGUI.open(player, ownProfile, plugin));
    }

    private void toggleChatNotify(LandClaimPlugin plugin, Player player) {
        var listenerManager = plugin.getListenerManager();
        if (listenerManager == null || listenerManager.getEventListener() == null) return;
        var eventListener = listenerManager.getEventListener();
        UUID playerId = player.getUniqueId();
        boolean enabled = !eventListener.isChatNotifyEnabled(playerId);
        eventListener.setChatNotifyEnabled(playerId, enabled);
        player.sendMessage(plugin.getConfigManager().getMessage(
                enabled ? "claim-notify-enabled" : "claim-notify-disabled"));
    }

    private void claimCurrentChunk(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        FoliaScheduler.runForPlayer(plugin, player, () -> {
            Chunk chunk = player.getLocation().getChunk();
            if (claimManager.claimChunk(player, chunk)) {
                ClaimProfile profile = claimManager.getActiveProfile(player);
                int count = profile != null ? profile.getOwnedChunks().size() : 1;
                int limit = claimManager.getClaimLimit(player);
                player.sendMessage(cm.getMessage("chunk-claimed",
                        "<chunks>", String.valueOf(count),
                        "<limit>", String.valueOf(limit)));
                plugin.getVisualizationManager().showTemporary(player);
                plugin.getListenerManager().getEventListener().updatePlayerClaimCache(player);
                updateActionBarInstant(plugin, player);
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.5f);
            }
        });
    }

    private void updateActionBarInstant(LandClaimPlugin plugin, Player player) {
        ConfigManager cm = plugin.getConfigManager();
        if (!cm.isActionBarEnabled()) return;
        ChunkPosition pos = new ChunkPosition(player.getLocation().getChunk());
        ClaimProfile profile = plugin.getClaimManager().getProfileAt(pos);
        String message;
        UUID playerId = player.getUniqueId();

        if (profile != null) {
            UUID ownerId = plugin.getClaimManager().getChunkOwner(pos);
            String ownerName = profile.getColoredOwnerName();
            String claimName = profile.getColoredName();
            if (playerId.equals(ownerId)) {
                message = cm.getActionBarMessage("actionbar-owned-by-you")
                        .replace("<claim>", claimName).replace("<name>", claimName);
            } else {
                String status = PermissionResolver.getPlayerStatus(profile, playerId);
                String key = (status.equals("member") || status.equals("trusted"))
                        ? "actionbar-trusted"
                        : (player.hasPermission("landclaim.admin") ? "actionbar-admin" : "actionbar-owned-by-other");
                message = cm.getActionBarMessage(key)
                        .replace("<owner>", ownerName).replace("<claim>", claimName).replace("<name>", claimName);
            }
        } else {
            message = cm.getActionBarMessage("actionbar-wilderness");
        }
        player.sendActionBar(MiniMessage.miniMessage().deserialize(message));
    }

    private void createProfile(LandClaimPlugin plugin, Player player, String name) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        UUID playerId = player.getUniqueId();

        if (!claimManager.canCreateProfile(playerId)) {
            player.sendMessage(cm.getMessage("cannot-claim-as-member"));
            return;
        }
        if (!cm.isMultiProfilesEnabled()) {
            if (claimManager.getProfile(playerId) != null) {
                player.sendMessage(cm.getMessage("already-has-profile"));
                return;
            }
        } else {
            List<ClaimProfile> owned = claimManager.getOwnedProfiles(playerId);
            if (owned.size() >= cm.getMaxProfilesPerPlayer() && !player.hasPermission("landclaim.admin")) {
                player.sendMessage(cm.getMessage("profile-limit-reached",
                        "<limit>", String.valueOf(cm.getMaxProfilesPerPlayer())));
                return;
            }
        }
        if (cm.isBannedClaimName(name)) {
            player.sendMessage(cm.getMessage("banned-claim-name"));
            return;
        }
        if (!claimManager.isClaimNameUnique(name)) {
            player.sendMessage(cm.getMessage("name-already-in-use"));
            return;
        }

        UUID profileId = cm.isMultiProfilesEnabled() ? UUID.randomUUID() : playerId;
        ClaimProfile profile = new ClaimProfile(profileId, playerId, name);
        plugin.getCacheManager().getProfileCache().put(profileId, profile);
        claimManager.saveAndSync(profile);

        ClaimPlayer cp = plugin.getCacheManager().getPlayerCache().getIfPresent(playerId);
        if (cp != null) {
            cp.setActiveProfileId(profileId);
            plugin.getDatabaseManager().getPlayerDao().savePlayer(cp);
        }
        player.sendMessage(cm.getMessage("profile-created", "<name>", name));
    }

    private void toggleVisibility(LandClaimPlugin plugin, Player player) {
        FoliaScheduler.runForPlayer(plugin, player, () -> {
            plugin.getVisualizationManager().toggleVisualization(player);
            player.sendMessage(plugin.getConfigManager().getMessage("claim-visibility-toggled"));
        });
    }

    private void toggleVisualizationMode(LandClaimPlugin plugin, Player player, String mode) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        FoliaScheduler.runForPlayer(plugin, player, () -> {
            ClaimProfile profile = claimManager.getActiveProfile(player);
            if (profile == null) {
                player.sendMessage(cm.getMessage("no-profile"));
                return;
            }
            String newMode = switch (mode.toLowerCase(Locale.ROOT)) {
                case "display_entities", "display-entities", "entity", "entities" -> "DISPLAY_ENTITY";
                case "particles", "particle" -> "PARTICLE";
                case "off" -> "OFF";
                default -> null;
            };
            if (newMode == null) {
                player.sendMessage(cm.getMessage("invalid-visualization-mode"));
                return;
            }
            profile.setVisualizationMode(newMode);
            claimManager.saveAndSync(profile);

            if ("OFF".equals(newMode)) {
                plugin.getVisualizationManager().disableVisualization(player);
            } else {
                plugin.getVisualizationManager().redrawDisplaysForPlayer(player);
            }
            String modeName = newMode.equals("DISPLAY_ENTITY") ? "Display Entities"
                    : newMode.equals("PARTICLE") ? "Particles" : "Off";
            player.sendMessage(cm.getMessage("visualization-mode-changed", "<mode>", modeName));
        });
    }

    private void togglePvp(LandClaimPlugin plugin, Player player, boolean enable, Integer time) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        FoliaScheduler.runAsync(plugin, () -> {
            ChunkPosition pos = new ChunkPosition(player.getLocation());
            ClaimProfile profile = claimManager.getProfileAt(pos);
            if (profile == null) {
                player.sendMessage(cm.getMessage("not-in-claim"));
                return;
            }
            if (!profile.isOwner(player.getUniqueId()) && !isCoOwner(profile, player.getUniqueId())) {
                player.sendMessage(cm.getMessage("no-permission"));
                return;
            }
            profile.setPvpEnabled(enable);
            if (enable && time != null) {
                long endTime = System.currentTimeMillis() + (time * 1000L);
                profile.setPvpTimerEnd(endTime);
                FoliaScheduler.runAsyncLater(plugin, () -> {
                    if (profile.isPvpEnabled() && profile.getPvpTimerEnd() == endTime) {
                        profile.setPvpEnabled(false);
                        profile.setPvpTimerEnd(0L);
                        plugin.getDatabaseManager().getProfileDao().saveProfile(profile);
                        Component expireMsg = cm.getMessage("pvp-disabled");
                        for (Player p2 : Bukkit.getOnlinePlayers()) {
                            FoliaScheduler.runForPlayer(plugin, p2, () -> {
                                if (profile.ownsChunk(new ChunkPosition(p2.getLocation()))) {
                                    p2.sendMessage(expireMsg);
                                }
                            });
                        }
                    }
                }, time * 20L);
            } else {
                profile.setPvpTimerEnd(0L);
            }
            plugin.getDatabaseManager().getProfileDao().saveProfile(profile);

            String messageKey = enable ? (time != null ? "pvp-enabled-temp" : "pvp-enabled") : "pvp-disabled";
            Component broadcastMsg = time != null
                    ? cm.getMessage(messageKey, "<time>", String.valueOf(time))
                    : cm.getMessage(messageKey);
            for (Player target : Bukkit.getOnlinePlayers()) {
                FoliaScheduler.runForPlayer(plugin, target, () -> {
                    if (profile.ownsChunk(new ChunkPosition(target.getLocation()))) {
                        target.sendMessage(broadcastMsg);
                    }
                });
            }
        });
    }

    private boolean isCoOwner(ClaimProfile profile, UUID playerId) {
        String roleName = profile.getMemberRole(playerId);
        if (roleName != null) {
            Role role = profile.getRoleByName(roleName);
            return role != null && role.getPriority() <= 10;
        }
        return false;
    }

    private void sendClaimInfo(LandClaimPlugin plugin, Player player) {
        ChunkPosition pos = new ChunkPosition(player.getLocation().getChunk());
        ClaimProfile profile = plugin.getClaimManager().getProfileAt(pos);
        if (profile == null) {
            player.sendMessage(plugin.getConfigManager().getMessage("not-in-claim"));
            return;
        }
        player.sendMessage(plugin.getConfigManager().getMessage("claim-info-owner",
                "<owner>", profile.getColoredOwnerName()));
    }

    private void setWarp(LandClaimPlugin plugin, Player player, String name, String visibility) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(cm.getMessage("no-profile"));
            return;
        }
        ChunkPosition pos = new ChunkPosition(player.getLocation().getChunk());
        ClaimProfile atLoc = claimManager.getProfileAt(pos);
        if (atLoc == null || (!atLoc.isOwner(player.getUniqueId()) && !atLoc.getProfileId().equals(profile.getProfileId()))) {
            player.sendMessage(cm.getMessage("not-in-own-claim"));
            return;
        }
        if (plugin.getWarpManager().getWarpCount(profile.getProfileId()) >= plugin.getWarpManager().getWarpLimit(player)) {
            player.sendMessage(cm.getMessage("warp-limit-reached"));
            return;
        }
        Warp existing = plugin.getWarpManager().getWarp(profile.getProfileId(), name);
        boolean finalPublic = visibility != null
                ? visibility.equalsIgnoreCase("public")
                : existing != null && existing.isPublic();

        boolean saved = plugin.getWarpManager().setWarp(
                profile.getProfileId(), name, player.getLocation(), Material.ENDER_PEARL, finalPublic);
        if (!saved) return;

        profile.addWarp(new Warp(name, player.getLocation(), Material.ENDER_PEARL, finalPublic));
        player.sendMessage(cm.getMessage("warp-set", "<name>", name));
        if (finalPublic) {
            player.sendMessage(cm.getMessage("warp-made-public", "<name>", name));
        } else if (existing != null && existing.isPublic()) {
            player.sendMessage(cm.getMessage("warp-made-private", "<name>", name));
        }
    }

    private void delWarp(LandClaimPlugin plugin, Player player, String name) {
        ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(plugin.getConfigManager().getMessage("no-profile"));
            return;
        }
        if (plugin.getWarpManager().deleteWarp(profile.getProfileId(), name)) {
            profile.removeWarp(name);
            player.sendMessage(plugin.getConfigManager().getMessage("warp-deleted", "<name>", name));
        } else {
            player.sendMessage(plugin.getConfigManager().getMessage("warp-not-found", "<name>", name));
        }
    }

    private void teleportToWarp(LandClaimPlugin plugin, Player player, String target, String subName) {
        ConfigManager cm = plugin.getConfigManager();
        if (plugin.getCombatManager().isInCombat(player)) {
            player.sendMessage(cm.getMessage("in-combat"));
            return;
        }
        String ownerQuery = null;
        String warpName;
        if (subName != null && !subName.isEmpty()) {
            ownerQuery = target;
            warpName = subName;
        } else if (target.contains(":")) {
            String[] parts = target.split(":", 2);
            ownerQuery = parts[0];
            warpName = parts[1];
        } else {
            warpName = target;
        }

        if (ownerQuery != null) {
            Map.Entry<UUID, Warp> match = plugin.getWarpManager().findPublicWarpByOwner(ownerQuery, warpName);
            if (match == null) {
                player.sendMessage(cm.getMessage("warp-not-found", "<name>", target));
                return;
            }
            Warp warp = match.getValue();
            String ownerName = PlayerLookup.resolveName(match.getKey());
            teleportWarpSafely(player, warp.getLocation(),
                    cm.getMessage("publicwarps-teleported", "<owner>", ownerName, "<name>", warp.getName()));
            return;
        }

        ClaimProfile profile = plugin.getClaimManager().getActiveProfile(player);
        if (profile != null) {
            Warp ownWarp = profile.getWarp(warpName);
            if (ownWarp != null) {
                teleportWarpSafely(player, ownWarp.getLocation(),
                        cm.getMessage("warp-teleport", "<name>", ownWarp.getName()));
                return;
            }
        }

        List<Map.Entry<UUID, Warp>> matches = plugin.getWarpManager().findAllPublicWarps(warpName);
        if (matches.isEmpty()) {
            player.sendMessage(cm.getMessage("warp-not-found", "<name>", warpName));
            return;
        }
        if (matches.size() == 1) {
            Map.Entry<UUID, Warp> single = matches.get(0);
            Warp warp = single.getValue();
            String ownerName = PlayerLookup.resolveName(single.getKey());
            teleportWarpSafely(player, warp.getLocation(),
                    cm.getMessage("publicwarps-teleported", "<owner>", ownerName, "<name>", warp.getName()));
            return;
        }
        WarpDisambiguationGUI.open(player, warpName, matches, plugin);
    }

    public static void teleportWarpSafely(Player player, Location loc, Component arrivalMessage) {
        if (loc == null || loc.getWorld() == null) return;
        World world = loc.getWorld();
        world.getChunkAtAsync(loc.getBlockX() >> 4, loc.getBlockZ() >> 4).thenAccept(chunk ->
                player.teleportAsync(loc, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(success -> {
                    if (success && arrivalMessage != null) {
                        player.sendMessage(arrivalMessage);
                    }
                }));
    }

    private ClaimProfile resolveProfileForMenu(LandClaimPlugin plugin, Player player) {
        ChunkPosition pos = new ChunkPosition(player.getLocation());
        ClaimProfile profileAtLoc = plugin.getClaimManager().getProfileAt(pos);
        if (profileAtLoc != null && (profileAtLoc.isOwner(player.getUniqueId())
                || PermissionResolver.hasPermission(profileAtLoc, player.getUniqueId(), "ADMIN_MENU"))) {
            return profileAtLoc;
        }
        ClaimProfile ownProfile = plugin.getClaimManager().getActiveProfile(player);
        if (ownProfile == null) {
            player.sendMessage(plugin.getConfigManager().getMessage("no-profile"));
        }
        return ownProfile;
    }

    private boolean checkMenuPermission(LandClaimPlugin plugin, Player player, ClaimProfile profile, String flag) {
        if (profile.canManage(player)
                || PermissionResolver.hasPermission(profile, player.getUniqueId(), flag)) {
            return true;
        }
        player.sendMessage(plugin.getConfigManager().getMessage("no-permission"));
        return false;
    }

    private void renameClaim(LandClaimPlugin plugin, Player player, String name) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(cm.getMessage("no-profile"));
            return;
        }
        if (!profile.canManage(player)) {
            player.sendMessage(cm.getMessage("not-owner"));
            return;
        }
        if (!NAME_PATTERN.matcher(name).matches()) {
            player.sendMessage(cm.getMessage("claim-name-invalid"));
            return;
        }
        if (cm.isBannedClaimName(name)) {
            player.sendMessage(cm.getMessage("banned-claim-name"));
            return;
        }
        boolean unique = claimManager.getAllProfiles().stream()
                .noneMatch(cp -> cp.getName().equalsIgnoreCase(name)
                        && !cp.getProfileId().equals(profile.getProfileId()));
        if (!unique) {
            player.sendMessage(cm.getMessage("name-already-in-use"));
            return;
        }
        profile.setName(name);
        claimManager.saveAndSync(profile);
        player.sendMessage(cm.getMessage("claim-renamed", "<name>", name));
    }

    private void changeClaimColor(LandClaimPlugin plugin, Player player, String colorInput) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        ClaimProfile profile = claimManager.getActiveProfile(player);
        if (profile == null) {
            player.sendMessage(cm.getMessage("no-profile"));
            return;
        }
        boolean canManageSettings = profile.canManage(player)
                || PermissionResolver.hasPermission(profile, player.getUniqueId(), "MANAGE_SETTINGS");
        if (!canManageSettings) {
            player.sendMessage(cm.getMessage("no-permission"));
            return;
        }
        String hex = NAMED_COLORS.get(colorInput.toLowerCase(Locale.ROOT));
        if (hex == null) {
            hex = colorInput.startsWith("#") ? colorInput : "#" + colorInput;
            if (!HEX_PATTERN.matcher(hex).matches()) {
                player.sendMessage(cm.getMessage("claim-color-invalid"));
                return;
            }
        }
        profile.setClaimColor(hex.toUpperCase(Locale.ROOT));
        claimManager.saveAndSync(profile);
        plugin.getHookManager().refreshMapHooks();
        plugin.getVisualizationManager().invalidateCache(profile.getProfileId());
        player.sendMessage(cm.getMessage("claim-color-changed"));
    }

    private void leaveClaim(LandClaimPlugin plugin, Player player, String claimName) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        UUID playerId = player.getUniqueId();
        ClaimProfile profile = claimManager.getProfileByName(claimName);
        if (profile == null || (!profile.isMember(playerId) && !profile.isTrusted(playerId))) {
            player.sendMessage(cm.getMessage("not-in-that-claim"));
            return;
        }
        if (profile.isMember(playerId)) {
            profile.removeMember(playerId);
        } else {
            profile.removeTrustedPlayer(playerId);
        }
        claimManager.saveAndSync(profile);
        player.sendMessage(cm.getMessage("claim-left",
                "<name>", profile.getColoredName(),
                "<owner>", profile.getColoredOwnerName()));
        plugin.getListenerManager().getEventListener().updatePlayerClaimCache(player);

        Player owner = Bukkit.getPlayer(profile.getOwnerId());
        if (owner != null && owner.isOnline()) {
            owner.sendMessage(cm.getMessage("member-left-claim", "<player>", player.getName()));
        }
    }
}
