package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.gui.MainMenuGUI;
import org.ayosynk.landClaimPlugin.managers.ClaimManager;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimPlayer;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.util.FoliaScheduler;
import org.ayosynk.landClaimPlugin.util.PlayerLookup;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.IntUnaryOperator;

/**
 * Handles all {@code /claim admin ...} subcommands under Paper Brigadier.
 * Permission-gated by {@code landclaim.admin}.
 */
public class AdminCommand implements LandClaimCommand {

    @Override
    public void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot) {
        LiteralArgumentBuilder<CommandSourceStack> admin = Commands.literal("admin")
                .requires(src -> src.getSender().hasPermission("landclaim.admin"));

        admin.then(Commands.literal("check")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.admin", this::sendAdminClaimInfo)));

        admin.then(Commands.literal("unclaim")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.admin", this::adminUnclaimCurrentChunk)));

        admin.then(Commands.literal("add")
                .then(Commands.literal("chunk")
                        .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin",
                                (p, s) -> handleAdminChunkOp(p, ctx.getSource(), null, ChunkOp.ADD)))
                        .then(Commands.argument("input", StringArgumentType.greedyString())
                                .suggests(OfflinePlayerSuggestions.adminChunk())
                                .executes(ctx -> {
                                    String input = StringArgumentType.getString(ctx, "input");
                                    return CommandHandler.runSender(ctx, "landclaim.admin",
                                            (p, s) -> handleAdminChunkOp(p, ctx.getSource(), input, ChunkOp.ADD));
                                }))));

        admin.then(Commands.literal("set")
                .then(Commands.literal("chunk")
                        .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin",
                                (p, s) -> handleAdminChunkOp(p, ctx.getSource(), null, ChunkOp.SET)))
                        .then(Commands.argument("input", StringArgumentType.greedyString())
                                .suggests(OfflinePlayerSuggestions.adminChunk())
                                .executes(ctx -> {
                                    String input = StringArgumentType.getString(ctx, "input");
                                    return CommandHandler.runSender(ctx, "landclaim.admin",
                                            (p, s) -> handleAdminChunkOp(p, ctx.getSource(), input, ChunkOp.SET));
                                }))));

        admin.then(Commands.literal("remove")
                .then(Commands.literal("chunk")
                        .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin",
                                (p, s) -> handleAdminChunkOp(p, ctx.getSource(), null, ChunkOp.REMOVE)))
                        .then(Commands.argument("input", StringArgumentType.greedyString())
                                .suggests(OfflinePlayerSuggestions.adminChunk())
                                .executes(ctx -> {
                                    String input = StringArgumentType.getString(ctx, "input");
                                    return CommandHandler.runSender(ctx, "landclaim.admin",
                                            (p, s) -> handleAdminChunkOp(p, ctx.getSource(), input, ChunkOp.REMOVE));
                                }))));

        admin.then(Commands.literal("reset")
                .then(Commands.literal("chunk")
                        .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin",
                                (p, s) -> handleAdminResetChunk(p, ctx.getSource(), null)))
                        .then(Commands.argument("input", StringArgumentType.greedyString())
                                .suggests(OfflinePlayerSuggestions.withSelectors())
                                .executes(ctx -> {
                                    String input = StringArgumentType.getString(ctx, "input");
                                    return CommandHandler.runSender(ctx, "landclaim.admin",
                                            (p, s) -> handleAdminResetChunk(p, ctx.getSource(), input));
                                }))));

        admin.then(Commands.literal("decay")
                .then(Commands.literal("run")
                        .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin",
                                (p, s) -> p.getClaimDecayManager().runDecayCheck(s))))
                .then(Commands.literal("exempt")
                        .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin",
                                (p, s) -> handleAdminDecayExempt(p, ctx.getSource(), null)))
                        .then(Commands.argument("input", StringArgumentType.greedyString())
                                .suggests(OfflinePlayerSuggestions.decayExempt())
                                .executes(ctx -> {
                                    String input = StringArgumentType.getString(ctx, "input");
                                    return CommandHandler.runSender(ctx, "landclaim.admin",
                                            (p, s) -> handleAdminDecayExempt(p, ctx.getSource(), input));
                                })))
                .then(Commands.literal("list")
                        .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin", this::adminDecayList))));

        admin.then(Commands.literal("edit")
                .then(Commands.argument("owner", StringArgumentType.greedyString())
                        .suggests(OfflinePlayerSuggestions.withSelectors())
                        .executes(ctx -> {
                            String ownerName = StringArgumentType.getString(ctx, "owner");
                            return CommandHandler.runPlayer(ctx, "landclaim.admin",
                                    (p, player) -> adminEditProfile(p, ctx.getSource(), player, ownerName));
                        })));

        admin.then(Commands.literal("trust")
                .then(Commands.literal("list")
                        .then(Commands.argument("owner", StringArgumentType.greedyString())
                                .suggests(OfflinePlayerSuggestions.withSelectors())
                                .executes(ctx -> {
                                    String ownerName = StringArgumentType.getString(ctx, "owner");
                                    return CommandHandler.runSender(ctx, "landclaim.admin",
                                            (p, s) -> adminTrustList(p, ctx.getSource(), ownerName));
                                })))
                .then(Commands.literal("who")
                        .then(Commands.argument("player", StringArgumentType.greedyString())
                                .suggests(OfflinePlayerSuggestions.withSelectors())
                                .executes(ctx -> {
                                    String playerName = StringArgumentType.getString(ctx, "player");
                                    return CommandHandler.runSender(ctx, "landclaim.admin",
                                            (p, s) -> adminTrustWho(p, ctx.getSource(), playerName));
                                }))));

        admin.then(Commands.literal("setalias")
                .then(Commands.argument("claim", StringArgumentType.word())
                        .then(Commands.argument("alias", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String claim = StringArgumentType.getString(ctx, "claim");
                                    String alias = StringArgumentType.getString(ctx, "alias");
                                    return CommandHandler.runSender(ctx, "landclaim.admin",
                                            (p, s) -> adminSetAlias(p, s, claim, alias));
                                }))));

        admin.then(Commands.literal("claim")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.admin", this::adminClaimCurrentChunk)));

        admin.then(Commands.literal("menu")
                .executes(ctx -> CommandHandler.runPlayer(ctx, "landclaim.admin", this::adminOpenMenu)));

        admin.then(Commands.literal("reload")
                .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin", (plugin, sender) -> {
                    plugin.reloadPlugin();
                    sender.sendMessage(plugin.getConfigManager().getMessage("reloaded"));
                })));

        admin.then(Commands.literal("raid")
                .executes(ctx -> CommandHandler.runSender(ctx, "landclaim.admin",
                        (plugin, sender) -> handleAdminRaid(plugin, sender, null)))
                .then(Commands.argument("state", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            String rem = builder.getRemainingLowerCase();
                            for (String opt : List.of("on", "off", "status")) {
                                if (opt.startsWith(rem)) builder.suggest(opt);
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> {
                            String state = StringArgumentType.getString(ctx, "state");
                            return CommandHandler.runSender(ctx, "landclaim.admin",
                                    (plugin, sender) -> handleAdminRaid(plugin, sender, state));
                        })));

        claimRoot.then(admin);
    }

    private void handleAdminRaid(LandClaimPlugin plugin, CommandSender sender, String arg) {
        ConfigManager cm = plugin.getConfigManager();
        if (arg == null) {
            boolean next = !cm.isRaidEnabled();
            cm.setRaidEnabled(next);
            sender.sendMessage(cm.getMessage(next ? "raid-enabled" : "raid-disabled"));
            return;
        }
        switch (arg.toLowerCase(java.util.Locale.ROOT)) {
            case "on", "enable", "true" -> {
                cm.setRaidEnabled(true);
                sender.sendMessage(cm.getMessage("raid-enabled"));
            }
            case "off", "disable", "false" -> {
                cm.setRaidEnabled(false);
                sender.sendMessage(cm.getMessage("raid-disabled"));
            }
            case "status" -> sender.sendMessage(cm.getMessage(cm.isRaidEnabled() ? "raid-status-on" : "raid-status-off"));
            default -> sender.sendMessage(cm.getMessage("invalid-command"));
        }
    }

    private enum ChunkOp { ADD, SET, REMOVE }

    private void handleAdminChunkOp(LandClaimPlugin plugin, CommandSourceStack source, String input, ChunkOp op) {
        CommandSender sender = source.getSender();
        ConfigManager cm = plugin.getConfigManager();
        List<String> tokens = tokenize(input);
        if (tokens.isEmpty() || tokens.size() > 2) {
            sender.sendMessage(cm.getMessage("invalid-command"));
            return;
        }

        String targetInput;
        int amount;
        boolean allowZero = (op == ChunkOp.SET);

        if (tokens.size() == 1) {
            Integer parsed = tryParseInt(tokens.get(0), allowZero);
            if (parsed != null) {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(cm.getMessage(op == ChunkOp.SET ? "player-not-found" : "player-not-found"));
                    return;
                }
                targetInput = p.getName();
                amount = parsed;
            } else if (op != ChunkOp.SET) {
                targetInput = tokens.get(0);
                amount = 1;
            } else {
                sender.sendMessage(cm.getMessage("invalid-command"));
                return;
            }
        } else {
            Integer a1 = tryParseInt(tokens.get(0), allowZero);
            Integer a2 = tryParseInt(tokens.get(1), allowZero);
            if (a2 != null && a1 == null) {
                targetInput = tokens.get(0);
                amount = a2;
            } else if (a1 != null && a2 == null) {
                targetInput = tokens.get(1);
                amount = a1;
            } else if (a1 != null) {
                targetInput = tokens.get(0);
                amount = a2;
            } else {
                sender.sendMessage(cm.getMessage("invalid-command"));
                return;
            }
        }

        List<OfflinePlayer> targets = resolveTargets(plugin, source, targetInput);
        if (targets.isEmpty()) {
            sender.sendMessage(cm.getMessage("player-not-found"));
            return;
        }

        switch (op) {
            case ADD -> modifyBonusChunks(plugin, sender, targets,
                    prev -> prev + amount,
                    (target, limit) -> sender.sendMessage(cm.getMessage("admin-add-chunk-success",
                            "<amount>", String.valueOf(amount),
                            "<player>", targetName(target))));
            case SET -> modifyBonusChunks(plugin, sender, targets,
                    prev -> amount,
                    (target, limit) -> sender.sendMessage(cm.getMessage("admin-set-chunk-success",
                            "<amount>", String.valueOf(amount),
                            "<player>", targetName(target),
                            "<limit>", String.valueOf(limit))));
            case REMOVE -> modifyBonusChunks(plugin, sender, targets,
                    prev -> Math.max(0, prev - amount),
                    (target, limit) -> sender.sendMessage(cm.getMessage("admin-remove-chunk-success",
                            "<amount>", String.valueOf(amount),
                            "<player>", targetName(target),
                            "<limit>", String.valueOf(limit))));
        }
    }

    private void handleAdminResetChunk(LandClaimPlugin plugin, CommandSourceStack source, String input) {
        CommandSender sender = source.getSender();
        ConfigManager cm = plugin.getConfigManager();
        List<String> tokens = tokenize(input);
        String targetInput;
        if (tokens.isEmpty()) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage(cm.getMessage("invalid-command"));
                return;
            }
            targetInput = p.getName();
        } else if (tokens.size() == 1) {
            targetInput = tokens.get(0);
        } else {
            sender.sendMessage(cm.getMessage("invalid-command"));
            return;
        }

        List<OfflinePlayer> targets = resolveTargets(plugin, source, targetInput);
        if (targets.isEmpty()) {
            sender.sendMessage(cm.getMessage("player-not-found"));
            return;
        }
        modifyBonusChunks(plugin, sender, targets,
                prev -> 0,
                (target, limit) -> sender.sendMessage(cm.getMessage("admin-reset-chunk-success",
                        "<player>", targetName(target),
                        "<limit>", String.valueOf(limit))));
    }

    private void modifyBonusChunks(LandClaimPlugin plugin, CommandSender sender, List<OfflinePlayer> targets,
            IntUnaryOperator updater, BiConsumer<OfflinePlayer, Integer> feedback) {
        ConfigManager cm = plugin.getConfigManager();
        ClaimManager claimManager = plugin.getClaimManager();
        FoliaScheduler.runAsync(plugin, () -> {
            for (OfflinePlayer target : targets) {
                if (target == null || target.getUniqueId() == null) continue;
                UUID targetId = target.getUniqueId();
                ClaimPlayer claimPlayer = plugin.getCacheManager().getPlayerCache().getIfPresent(targetId);
                boolean inCache = claimPlayer != null;
                if (!inCache) {
                    try {
                        claimPlayer = plugin.getDatabaseManager().getPlayerDao().getPlayer(targetId).join();
                    } catch (Exception e) {
                        plugin.getLogger().severe("Failed to load player data for admin chunk edit: " + e.getMessage());
                        sender.sendMessage(cm.getMessage("player-not-found"));
                        continue;
                    }
                }
                if (claimPlayer == null) {
                    claimPlayer = new ClaimPlayer(targetId);
                }
                claimPlayer.setBonusClaimBlocks(updater.applyAsInt(claimPlayer.getBonusClaimBlocks()));
                plugin.getDatabaseManager().getPlayerDao().savePlayer(claimPlayer).join();
                if (inCache) {
                    plugin.getCacheManager().getPlayerCache().put(targetId, claimPlayer);
                }
                int totalLimit = claimManager.getClaimLimit(targetId);
                feedback.accept(target, totalLimit);
            }
        });
    }

    private void handleAdminDecayExempt(LandClaimPlugin plugin, CommandSourceStack source, String input) {
        CommandSender sender = source.getSender();
        ConfigManager cm = plugin.getConfigManager();
        List<String> tokens = tokenize(input);
        if (tokens.isEmpty() || tokens.size() > 2) {
            sender.sendMessage(cm.getMessage("invalid-command"));
            return;
        }
        String targetInput = tokens.get(0);
        Boolean explicitState = null;
        if (tokens.size() == 2) {
            if ("true".equalsIgnoreCase(tokens.get(1))) explicitState = Boolean.TRUE;
            else if ("false".equalsIgnoreCase(tokens.get(1))) explicitState = Boolean.FALSE;
            else {
                sender.sendMessage(cm.getMessage("invalid-command"));
                return;
            }
        }
        List<OfflinePlayer> targets = resolveTargets(plugin, source, targetInput);
        if (targets.isEmpty()) {
            sender.sendMessage(cm.getMessage("player-not-found"));
            return;
        }
        final Boolean forcedState = explicitState;
        for (OfflinePlayer target : targets) {
            if (target == null || target.getUniqueId() == null) continue;
            UUID targetId = target.getUniqueId();
            FoliaScheduler.runAsync(plugin, () -> {
                boolean currentState = plugin.getClaimDecayManager().isExempt(targetId, null);
                boolean newState = forcedState != null ? forcedState : !currentState;
                plugin.getClaimDecayManager().setExempt(targetId, newState);
                String statusStr = cm.getRawTemplate(
                        newState ? "admin.decay-status-exempt" : "admin.decay-status-not-exempt");
                sender.sendMessage(cm.getMessage("admin-decay-exempt-set",
                        "<player>", targetName(target),
                        "<status>", statusStr));
            });
        }
    }

    private void adminDecayList(LandClaimPlugin plugin, CommandSender sender) {
        ConfigManager cm = plugin.getConfigManager();
        FoliaScheduler.runAsync(plugin, () -> {
            try {
                List<UUID> exemptIds = plugin.getDatabaseManager().getPlayerDao().getExemptPlayerIds().join();
                if (exemptIds.isEmpty()) {
                    sender.sendMessage(cm.getMessage("admin.decay-list-empty"));
                    return;
                }
                sender.sendMessage(cm.getMessage("admin.decay-list-header",
                        "<count>", String.valueOf(exemptIds.size())));
                for (UUID id : exemptIds) {
                    sender.sendMessage(cm.getMessage("admin.decay-list-entry",
                            "<player>", escapeMiniMessage(PlayerLookup.resolveName(id)),
                            "<uuid>", id.toString()));
                }
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to retrieve exempt players list: " + e.getMessage());
                sender.sendMessage(cm.getMessage("admin.decay-list-error"));
            }
        });
    }

    private void adminEditProfile(LandClaimPlugin plugin, CommandSourceStack source, Player player, String ownerName) {
        OfflinePlayer target = resolveSinglePlayer(plugin, source, ownerName);
        if (target == null || target.getUniqueId() == null) {
            player.sendMessage(plugin.getConfigManager().getMessage("player-not-found"));
            return;
        }
        ClaimProfile profile = plugin.getClaimManager().getProfile(target.getUniqueId());
        if (profile == null) {
            player.sendMessage(plugin.getConfigManager().getMessage("no-profile-found"));
            return;
        }
        FoliaScheduler.runForPlayer(plugin, player, () -> MainMenuGUI.open(player, profile, plugin));
        player.sendMessage(plugin.getConfigManager().getMessage("admin-editing-profile",
                "<player>", targetName(target)));
    }

    private void adminTrustList(LandClaimPlugin plugin, CommandSourceStack source, String ownerName) {
        CommandSender sender = source.getSender();
        ConfigManager cm = plugin.getConfigManager();
        OfflinePlayer owner = resolveSinglePlayer(plugin, source, ownerName);
        if (owner == null || owner.getUniqueId() == null) {
            sender.sendMessage(cm.getMessage("player-not-found"));
            return;
        }
        FoliaScheduler.runAsync(plugin, () -> {
            ClaimProfile profile = plugin.getClaimManager().getProfile(owner.getUniqueId());
            if (profile == null) {
                sender.sendMessage(cm.getMessage("no-profile-found"));
                return;
            }
            var trusted = profile.getTrustedPlayerFlags();
            if (trusted.isEmpty()) {
                sender.sendMessage(cm.getMessage("trust-list-empty"));
                return;
            }
            String safeOwner = escapeMiniMessage(owner.getName() != null ? owner.getName() : ownerName);
            sender.sendMessage(cm.getMessage("admin.trust-list-header", "<player>", safeOwner));
            for (UUID trustedId : trusted.keySet()) {
                sender.sendMessage(cm.getMessage("admin.trust-list-entry",
                        "<player>", escapeMiniMessage(PlayerLookup.resolveName(trustedId))));
            }
        });
    }

    private void adminTrustWho(LandClaimPlugin plugin, CommandSourceStack source, String playerName) {
        CommandSender sender = source.getSender();
        ConfigManager cm = plugin.getConfigManager();
        OfflinePlayer target = resolveSinglePlayer(plugin, source, playerName);
        if (target == null || target.getUniqueId() == null) {
            sender.sendMessage(cm.getMessage("player-not-found"));
            return;
        }
        UUID targetId = target.getUniqueId();
        FoliaScheduler.runAsync(plugin, () -> {
            boolean foundAny = false;
            String safeTarget = escapeMiniMessage(target.getName() != null ? target.getName() : playerName);
            sender.sendMessage(cm.getMessage("admin.trust-who-header", "<player>", safeTarget));
            for (ClaimProfile profile : plugin.getCacheManager().getProfileCache().asMap().values()) {
                if (profile.isTrusted(targetId)) {
                    foundAny = true;
                    sender.sendMessage(cm.getMessage("admin.trust-who-entry",
                            "<claim>", escapeMiniMessage(profile.getDisplayOwnerName())));
                }
            }
            if (!foundAny) {
                sender.sendMessage(cm.getMessage("admin.trust-who-empty"));
            }
        });
    }

    private void adminSetAlias(LandClaimPlugin plugin, CommandSender sender, String claimName, String alias) {
        ConfigManager cm = plugin.getConfigManager();
        FoliaScheduler.runAsync(plugin, () -> {
            ClaimProfile profile = plugin.getClaimManager().getProfileByNameOrOwner(claimName);
            if (profile == null) {
                sender.sendMessage(cm.getMessage("no-profile-found"));
                return;
            }
            String safeClaim = escapeMiniMessage(profile.getName());
            if ("reset".equalsIgnoreCase(alias) || "none".equalsIgnoreCase(alias)) {
                profile.setOwnerAlias(null);
                sender.sendMessage(cm.getMessage("admin.alias-reset", "<claim>", safeClaim));
            } else {
                profile.setOwnerAlias(alias);
                sender.sendMessage(cm.getMessage("admin.alias-set",
                        "<claim>", safeClaim, "<alias>", escapeMiniMessage(alias)));
            }
            plugin.getDatabaseManager().getProfileDao().saveProfile(profile);
        });
    }

    private void adminClaimCurrentChunk(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ConfigManager cm = plugin.getConfigManager();
        ChunkPosition pos = new ChunkPosition(player.getLocation());

        if (claimManager.isChunkClaimed(pos)) {
            UUID ownerId = claimManager.getChunkOwner(pos);
            ClaimProfile existingProfile = claimManager.getProfile(ownerId);
            String ownerName = existingProfile != null
                    ? existingProfile.getDisplayOwnerName()
                    : PlayerLookup.resolveName(ownerId);
            player.sendMessage(cm.getMessage("admin-already-claimed", "<owner>", ownerName));
            return;
        }

        ClaimProfile adminProfile = claimManager.getProfile(ClaimProfile.ADMIN_PROFILE_ID);
        if (adminProfile == null) {
            adminProfile = new ClaimProfile(ClaimProfile.ADMIN_PROFILE_ID, ClaimProfile.ADMIN_PROFILE_ID, "Admin");
            plugin.getCacheManager().getProfileCache().put(adminProfile.getProfileId(), adminProfile);
        }
        adminProfile.addChunk(pos);
        claimManager.addToSpatialIndex(pos, adminProfile);
        claimManager.saveAndSync(adminProfile);
        plugin.getVisualizationManager().invalidateCache(adminProfile.getProfileId());
        plugin.getHookManager().refreshMapHooks();
        player.sendMessage(cm.getMessage("admin-chunk-claimed"));
    }

    private void adminOpenMenu(LandClaimPlugin plugin, Player player) {
        ClaimManager claimManager = plugin.getClaimManager();
        ClaimProfile adminProfile = claimManager.getProfile(ClaimProfile.ADMIN_PROFILE_ID);
        if (adminProfile == null) {
            adminProfile = new ClaimProfile(ClaimProfile.ADMIN_PROFILE_ID, ClaimProfile.ADMIN_PROFILE_ID, "Admin");
            plugin.getCacheManager().getProfileCache().put(adminProfile.getProfileId(), adminProfile);
            claimManager.saveAndSync(adminProfile);
        }
        final ClaimProfile finalProfile = adminProfile;
        FoliaScheduler.runForPlayer(plugin, player, () -> MainMenuGUI.open(player, finalProfile, plugin));
    }

    private void sendAdminClaimInfo(LandClaimPlugin plugin, Player player) {
        ChunkPosition pos = new ChunkPosition(player.getLocation().getChunk());
        ClaimProfile profile = plugin.getClaimManager().getProfileAt(pos);
        if (profile == null) {
            player.sendMessage(plugin.getConfigManager().getMessage("not-in-claim"));
            return;
        }
        player.sendMessage(plugin.getConfigManager().getMessage("admin-claim-info-owned-by",
                "<owner>", profile.getDisplayOwnerName(),
                "<uuid>", profile.getProfileId().toString()));
        player.sendMessage(plugin.getConfigManager().getMessage("admin-claim-info-id",
                "<id>", profile.getName()));
    }

    private void adminUnclaimCurrentChunk(LandClaimPlugin plugin, Player player) {
        FoliaScheduler.runForPlayer(plugin, player, () -> {
            Chunk chunk = player.getLocation().getChunk();
            ChunkPosition pos = new ChunkPosition(chunk);
            ClaimProfile profile = plugin.getClaimManager().getProfileAt(pos);
            if (profile == null) {
                player.sendMessage(plugin.getConfigManager().getMessage("not-in-claim"));
                return;
            }
            if (plugin.getClaimManager().unclaimChunk(chunk, player.getUniqueId(),
                    org.ayosynk.landClaimPlugin.api.event.ClaimDeleteEvent.DeleteReason.ADMIN_UNCLAIM)) {
                player.sendMessage(plugin.getConfigManager().getMessage("admin-bypassed-unclaim"));
            }
        });
    }

    // --- Target / Selector / Token helpers ---

    private List<OfflinePlayer> resolveTargets(LandClaimPlugin plugin, CommandSourceStack stack, String input) {
        if (input == null || input.isBlank()) return List.of();
        CommandSender sender = stack != null ? stack.getSender() : null;
        Location location = stack != null ? stack.getLocation() : null;
        Entity executor = stack != null ? stack.getExecutor() : null;

        if (input.startsWith("@")) {
            CommandSender effectiveSender = sender;
            if (executor instanceof Player p) effectiveSender = p;
            else if (sender instanceof ProxiedCommandSender pcs && pcs.getCallee() instanceof Player p) effectiveSender = p;

            List<OfflinePlayer> selected = selectEntitiesSafely(plugin, effectiveSender, input);
            if (!selected.isEmpty()) return selected;

            if ("@s".equalsIgnoreCase(input)) {
                if (executor instanceof Player p) return List.of(p);
                if (sender instanceof Player p) return List.of(p);
                if (sender instanceof ProxiedCommandSender pcs && pcs.getCallee() instanceof Player p) return List.of(p);
                Player nearest = findNearestPlayer(location);
                return nearest != null ? List.of(nearest) : List.of();
            } else if ("@p".equalsIgnoreCase(input) || "@nearest".equalsIgnoreCase(input)) {
                if (location != null && location.getWorld() != null) {
                    Player nearest = findNearestPlayer(location);
                    if (nearest != null) return List.of(nearest);
                }
                if (sender instanceof Player p) return List.of(p);
                Player first = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
                return first != null ? List.of(first) : List.of();
            } else if ("@a".equalsIgnoreCase(input)) {
                return new ArrayList<>(Bukkit.getOnlinePlayers());
            } else if ("@r".equalsIgnoreCase(input)) {
                var online = new ArrayList<>(Bukkit.getOnlinePlayers());
                if (!online.isEmpty()) {
                    return List.of(online.get(new Random().nextInt(online.size())));
                }
                return List.of();
            }
        }

        Player onlinePlayer = Bukkit.getPlayerExact(input);
        if (onlinePlayer != null) return List.of(onlinePlayer);

        try {
            UUID uuid = UUID.fromString(input);
            OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
            if (op.hasPlayedBefore() || op.isOnline()) return List.of(op);
        } catch (IllegalArgumentException ignored) {
        }

        UUID cachedUuid = PlayerLookup.resolveCachedUuid(input);
        if (cachedUuid != null) {
            return List.of(Bukkit.getOfflinePlayer(cachedUuid));
        }

        OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(input);
        if (offlinePlayer != null && (offlinePlayer.hasPlayedBefore() || offlinePlayer.isOnline())) {
            return List.of(offlinePlayer);
        }
        return List.of();
    }

    private List<OfflinePlayer> selectEntitiesSafely(LandClaimPlugin plugin, CommandSender sender, String selector) {
        if (sender == null) return List.of();
        if (Bukkit.isPrimaryThread()) return doSelectEntities(sender, selector);
        CompletableFuture<List<OfflinePlayer>> future = new CompletableFuture<>();
        FoliaScheduler.runTask(plugin, () -> {
            try {
                future.complete(doSelectEntities(sender, selector));
            } catch (Throwable t) {
                future.complete(List.of());
            }
        });
        try {
            return future.get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<OfflinePlayer> doSelectEntities(CommandSender sender, String selector) {
        try {
            List<Entity> entities = Bukkit.selectEntities(sender, selector);
            List<OfflinePlayer> players = new ArrayList<>();
            for (Entity entity : entities) {
                if (entity instanceof Player player) players.add(player);
            }
            return players;
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    private Player findNearestPlayer(Location location) {
        if (location == null || location.getWorld() == null) {
            return Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        }
        Player nearest = null;
        double minDistanceSq = Double.MAX_VALUE;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getWorld().equals(location.getWorld())) {
                double distSq = player.getLocation().distanceSquared(location);
                if (distSq < minDistanceSq) {
                    minDistanceSq = distSq;
                    nearest = player;
                }
            }
        }
        return nearest != null ? nearest : Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
    }

    private OfflinePlayer resolveSinglePlayer(LandClaimPlugin plugin, CommandSourceStack source, String input) {
        List<OfflinePlayer> targets = resolveTargets(plugin, source, input);
        return targets.isEmpty() ? null : targets.get(0);
    }

    private List<String> tokenize(String input) {
        if (input == null || input.isBlank()) return List.of();
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inBracket = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '[') {
                inBracket = true;
                current.append(c);
            } else if (c == ']') {
                inBracket = false;
                current.append(c);
            } else if (Character.isWhitespace(c) && !inBracket) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (current.length() > 0) tokens.add(current.toString());
        return tokens;
    }

    private Integer tryParseInt(String input, boolean allowZero) {
        if (input == null) return null;
        try {
            int val = Integer.parseInt(input);
            return (allowZero ? val >= 0 : val > 0) ? val : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String targetName(OfflinePlayer target) {
        return target.getName() != null ? target.getName() : String.valueOf(target.getUniqueId());
    }

    private static String escapeMiniMessage(String input) {
        if (input == null) return "";
        return input.replace("\\", "\\\\").replace("<", "\\<").replace(">", "\\>");
    }
}
