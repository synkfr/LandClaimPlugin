package org.ayosynk.landClaimPlugin.gui.dialog;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.config.menus.ClaimSettingsConfig;
import org.ayosynk.landClaimPlugin.config.menus.TitleSettingsConfig;
import org.ayosynk.landClaimPlugin.gui.ChangeClaimColorGUI;
import org.ayosynk.landClaimPlugin.gui.ClaimSettingsGUI;
import org.ayosynk.landClaimPlugin.gui.GuiHelper;
import org.ayosynk.landClaimPlugin.gui.MainMenuGUI;
import org.ayosynk.landClaimPlugin.gui.RenameClaimGUI;
import org.ayosynk.landClaimPlugin.gui.RoleEditGUI;
import org.ayosynk.landClaimPlugin.gui.RoleManagementGUI;
import org.ayosynk.landClaimPlugin.gui.RoleSetupGUI;
import org.ayosynk.landClaimPlugin.gui.TitleToggleGUI;
import org.ayosynk.landClaimPlugin.gui.framework.CustomGui;
import org.ayosynk.landClaimPlugin.gui.framework.SlotDefinition;
import org.ayosynk.landClaimPlugin.managers.ConfigManager;
import org.ayosynk.landClaimPlugin.managers.PermissionResolver;
import org.ayosynk.landClaimPlugin.models.ChunkPosition;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.ayosynk.landClaimPlugin.models.Role;
import org.ayosynk.landClaimPlugin.util.FoliaScheduler;
import org.ayosynk.landClaimPlugin.util.GeyserFormHelper;
import org.ayosynk.landClaimPlugin.util.GeyserHelper;
import org.ayosynk.landClaimPlugin.util.PlayerLookup;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Native Paper 1.21.6+ {@link Dialog} screens for forms, settings, and confirmations.
 * Bedrock clients route automatically through {@link GeyserFormHelper} (with a Chest GUI
 * fallback for confirmations if Floodgate/Geyser forms are disabled).
 */
public final class ClaimDialogs {

    private static final Pattern CLAIM_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9 ]{3,32}$");
    private static final Pattern ROLE_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_ -]{2,24}$");
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final ClickCallback.Options SINGLE_USE = ClickCallback.Options.builder().uses(1).build();

    private ClaimDialogs() {
    }

    /**
     * Prompts the player for single-line text via native Paper Dialog (Java)
     * or Geyser CustomForm (Bedrock).
     */
    public static void promptText(LandClaimPlugin plugin, Player player, String titleRaw, String labelRaw,
            String initialValue, int maxLength, Consumer<String> onSubmit, Runnable onCancel) {
        if (GeyserFormHelper.shouldUseForms(player)) {
            GeyserFormHelper.sendCustomFormTextInput(
                    player,
                    plain(titleRaw),
                    "",
                    plain(labelRaw),
                    initialValue != null ? initialValue : "",
                    input -> FoliaScheduler.runForPlayer(plugin, player, () -> {
                        if (input == null) {
                            if (onCancel != null) onCancel.run();
                        } else {
                            onSubmit.accept(input);
                        }
                    }));
            return;
        }

        if (GeyserHelper.isBedrockPlayer(player)) {
            player.sendMessage(plugin.getConfigManager().getMessage("bedrock.geyser-chat-cancelled"));
            if (onCancel != null) onCancel.run();
            return;
        }

        ConfigManager cm = plugin.getConfigManager();
        ActionButton saveBtn = callbackButton(plugin, player,
                cm.getRawComponent("gui.anvil-save"), null, 110, (view, aud) -> {
                    String value = view.getText("input");
                    if (value == null) {
                        if (onCancel != null) onCancel.run();
                    } else {
                        onSubmit.accept(value);
                    }
                });
        ActionButton cancelBtn = callbackButton(plugin, player,
                cm.getRawComponent("gui.confirm-no-name"), null, 110, (view, aud) -> {
                    if (onCancel != null) onCancel.run();
                });

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(mm(titleRaw))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .inputs(List.of(DialogInput.text("input", mm(labelRaw))
                                .initial(initialValue != null ? initialValue : "")
                                .maxLength(Math.max(1, maxLength))
                                .width(220)
                                .build()))
                        .build())
                .type(DialogType.confirmation(saveBtn, cancelBtn)));

        showDialog(player, dialog);
    }

    /**
     * Prompts the player for confirmation via native Paper Dialog (Java),
     * Geyser ModalForm (Bedrock), or 3-row Chest fallback if Geyser forms are absent.
     */
    public static void confirm(LandClaimPlugin plugin, Player player, String titleRaw, String bodyRaw,
            Runnable onConfirm, Runnable onCancel) {
        ConfigManager cm = plugin.getConfigManager();
        if (GeyserFormHelper.shouldUseForms(player)) {
            GeyserFormHelper.sendModalForm(
                    player,
                    plain(titleRaw),
                    bodyRaw != null ? plain(bodyRaw) : "",
                    plain(cm.getRawTemplate("gui.confirm-yes-name")),
                    plain(cm.getRawTemplate("gui.confirm-no-name")),
                    confirmed -> FoliaScheduler.runForPlayer(plugin, player, () -> {
                        if (confirmed) {
                            onConfirm.run();
                        } else if (onCancel != null) {
                            onCancel.run();
                        }
                    }));
            return;
        }

        if (GeyserHelper.isBedrockPlayer(player)) {
            openChestConfirmFallback(plugin, player, titleRaw, onConfirm, onCancel);
            return;
        }

        ActionButton yesBtn = callbackButton(plugin, player,
                cm.getRawComponent("gui.confirm-yes-name"),
                cm.getRawComponent("gui.confirm-yes-lore"),
                110, (view, aud) -> onConfirm.run());
        ActionButton noBtn = callbackButton(plugin, player,
                cm.getRawComponent("gui.confirm-no-name"),
                cm.getRawComponent("gui.confirm-no-lore"),
                110, (view, aud) -> {
                    if (onCancel != null) onCancel.run();
                });

        List<DialogBody> body = bodyRaw != null && !bodyRaw.isBlank()
                ? List.of(DialogBody.plainMessage(mm(bodyRaw)))
                : List.of();

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(mm(titleRaw))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(body)
                        .build())
                .type(DialogType.confirmation(yesBtn, noBtn)));

        showDialog(player, dialog);
    }

    /**
     * Opens the native Claim Settings dialog for Java clients (or delegates Bedrock to Chest GUI).
     */
    public static void openClaimSettings(Player player, ClaimProfile profile, LandClaimPlugin plugin) {
        if (!GuiHelper.checkMenuPermission(player, "settings", plugin)) {
            return;
        }
        if (GeyserHelper.isBedrockPlayer(player)) {
            ClaimSettingsGUI.openChest(player, profile, plugin);
            return;
        }

        ConfigManager cm = plugin.getConfigManager();
        ClaimSettingsConfig config = cm.getClaimSettingsConfig();
        boolean canManage = profile.canManage(player);
        boolean canManageSettings = canManage
                || PermissionResolver.hasPermission(profile, player.getUniqueId(), "MANAGE_SETTINGS");
        boolean canManageRoles = canManage
                || PermissionResolver.hasPermission(profile, player.getUniqueId(), "MANAGE_ROLES");

        String claimName = profile.getName() != null ? profile.getName()
                : cm.getRawTemplate("gui.default-unnamed-claim");
        String ownerName = profile.getDisplayOwnerName();
        int claimLimit = plugin.getClaimManager().getClaimLimit(profile.getOwnerId());

        String summary = "<color:#A0A0A0>Owner <color:#00E262>" + ownerName
                + " <color:#A0A0A0>· Chunks <color:#FFFFFF>" + profile.getOwnedChunks().size()
                + "<color:#A0A0A0>/<color:#FFFFFF>" + claimLimit
                + " <color:#A0A0A0>· Warps <color:#FFFFFF>" + profile.getWarps().size();

        List<ActionButton> actions = new ArrayList<>();

        if (canManageSettings) {
            actions.add(callbackButton(plugin, player,
                    mm(config.rename.name), loreToTooltip(config.rename.lore), 150,
                    (v, a) -> openRenameDialog(player, profile, plugin)));
            actions.add(callbackButton(plugin, player,
                    mm(config.color.name), loreToTooltip(config.color.lore), 150,
                    (v, a) -> ChangeClaimColorGUI.open(player, profile, plugin)));
        }

        if (canManageRoles) {
            actions.add(callbackButton(plugin, player,
                    mm(config.roles.name), loreToTooltip(config.roles.lore), 150,
                    (v, a) -> RoleManagementGUI.open(player, profile, plugin)));
        }

        if (canManageSettings) {
            actions.add(callbackButton(plugin, player,
                    mm(config.titleToggle.name), loreToTooltip(config.titleToggle.lore), 150,
                    (v, a) -> openTitleSettings(player, profile, plugin)));

            String visLabel = "<color:#00E262><b>Borders <color:#A0A0A0>· <color:#FFFFFF>"
                    + ("DISPLAY_ENTITY".equals(profile.getVisualizationMode()) ? "Entities" : "Particles");
            actions.add(callbackButton(plugin, player,
                    mm(visLabel), loreToTooltip(config.visibility.lore), 150, (v, a) -> {
                        String newMode = "DISPLAY_ENTITY".equals(profile.getVisualizationMode())
                                ? "PARTICLE" : "DISPLAY_ENTITY";
                        profile.setVisualizationMode(newMode);
                        plugin.getClaimManager().saveAndSync(profile);
                        plugin.getVisualizationManager().invalidateCache(profile.getProfileId());
                        for (Player online : Bukkit.getOnlinePlayers()) {
                            if (online.getWorld() == null) continue;
                            ChunkPosition pos = new ChunkPosition(online.getLocation());
                            ClaimProfile standing = plugin.getClaimManager().getProfileAt(pos);
                            if (standing != null && standing.getProfileId().equals(profile.getProfileId())) {
                                plugin.getVisualizationManager().invalidateCache(online.getUniqueId());
                            }
                        }
                        player.sendMessage(cm.getMessage("visibility-mode-changed", "<mode>", newMode));
                        openClaimSettings(player, profile, plugin);
                    }));

            String pvpState = profile.isPvpEnabled() ? "<color:#00E262>ON" : "<color:#E20000>OFF";
            actions.add(callbackButton(plugin, player,
                    mm("<color:#E20000><b>PvP <color:#A0A0A0>· " + pvpState),
                    loreToTooltip(config.pvpToggle.lore), 150, (v, a) -> {
                        if (cm.getPluginConfig().pvp.forceEnabled) {
                            player.sendMessage(cm.getMessage("pvp-force-locked"));
                            openClaimSettings(player, profile, plugin);
                            return;
                        }
                        boolean next = !profile.isPvpEnabled();
                        profile.setPvpEnabled(next);
                        profile.setPvpTimerEnd(0);
                        plugin.getClaimManager().saveAndSync(profile);
                        player.sendMessage(cm.getMessage(next ? "pvp-enabled" : "pvp-disabled"));
                        openClaimSettings(player, profile, plugin);
                    }));

            String tntState = profile.isTntEnabled() ? "<color:#00E262>ON" : "<color:#E20000>OFF";
            actions.add(callbackButton(plugin, player,
                    mm("<color:#E2B700><b>TNT <color:#A0A0A0>· " + tntState),
                    loreToTooltip(config.tntToggle.lore), 150, (v, a) -> {
                        boolean next = !profile.isTntEnabled();
                        profile.setTntEnabled(next);
                        plugin.getClaimManager().saveAndSync(profile);
                        player.sendMessage(cm.getMessage(next ? "tnt-enabled" : "tnt-disabled"));
                        openClaimSettings(player, profile, plugin);
                    }));

            String mobState = profile.isMobSpawningEnabled() ? "<color:#00E262>ON" : "<color:#E20000>OFF";
            actions.add(callbackButton(plugin, player,
                    mm("<color:#00E262><b>Mob Spawning <color:#A0A0A0>· " + mobState),
                    loreToTooltip(config.mobSpawningToggle.lore), 150, (v, a) -> {
                        boolean next = !profile.isMobSpawningEnabled();
                        profile.setMobSpawningEnabled(next);
                        plugin.getClaimManager().saveAndSync(profile);
                        player.sendMessage(cm.getMessage(next ? "mob-spawning-enabled" : "mob-spawning-disabled"));
                        openClaimSettings(player, profile, plugin);
                    }));

            String fluidState = profile.isFluidFlowEnabled() ? "<color:#00E262>ON" : "<color:#E20000>OFF";
            actions.add(callbackButton(plugin, player,
                    mm("<color:#00E262><b>Fluid Flow <color:#A0A0A0>· " + fluidState),
                    loreToTooltip(config.fluidFlowToggle.lore), 150, (v, a) -> {
                        boolean next = !profile.isFluidFlowEnabled();
                        profile.setFluidFlowEnabled(next);
                        plugin.getClaimManager().saveAndSync(profile);
                        player.sendMessage(cm.getMessage(next ? "fluid-flow-enabled" : "fluid-flow-disabled"));
                        openClaimSettings(player, profile, plugin);
                    }));

            String locatorState = profile.isHideFromLocatorBar() ? "<color:#E2B700>HIDDEN" : "<color:#00E262>VISIBLE";
            actions.add(callbackButton(plugin, player,
                    mm("<color:#FFFFFF><b>Locator Bar <color:#A0A0A0>· " + locatorState),
                    mm("<color:#A0A0A0>Hide players inside this claim from the 1.21.6+ Locator Bar"),
                    150, (v, a) -> {
                        boolean next = !profile.isHideFromLocatorBar();
                        profile.setHideFromLocatorBar(next);
                        plugin.getClaimManager().saveAndSync(profile);
                        plugin.getLocatorBarManager().refreshClaim(profile);
                        openClaimSettings(player, profile, plugin);
                    }));
        }

        if (profile.isOwner(player.getUniqueId()) || player.hasPermission("landclaim.admin")) {
            actions.add(callbackButton(plugin, player,
                    mm(config.abandonAll.name), loreToTooltip(config.abandonAll.lore), 150,
                    (v, a) -> confirm(plugin, player,
                            cm.getRawTemplate("gui.confirm-abandon-all"),
                            cm.getRawTemplate("bedrock.geyser-abandon-content"),
                            () -> {
                                if (plugin.getClaimManager().isClaimLocked(player, profile)) {
                                    return;
                                }
                                int chunks = plugin.getClaimManager().abandonProfile(profile.getProfileId());
                                player.sendMessage(cm.getMessage("profile-abandoned", "<chunks>", String.valueOf(chunks)));
                                plugin.getVisualizationManager().invalidateCache(profile.getProfileId());
                                plugin.getHookManager().refreshMapHooks();
                                plugin.getListenerManager().getEventListener().updatePlayerClaimCache(player);
                            },
                            () -> openClaimSettings(player, profile, plugin))));
        }

        if (actions.isEmpty()) {
            player.sendMessage(cm.getMessage("no-permission"));
            return;
        }

        ActionButton backBtn = callbackButton(plugin, player,
                mm(config.back.name), loreToTooltip(config.back.lore), 150,
                (v, a) -> MainMenuGUI.open(player, profile, plugin));

        String titleRaw = config.title
                .replace("<claim>", claimName)
                .replace("{claim_name}", claimName);

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(mm(titleRaw))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(mm(summary))))
                        .build())
                .type(DialogType.multiAction(actions)
                        .columns(2)
                        .exitAction(backBtn)
                        .build()));

        showDialog(player, dialog);
    }

    /**
     * Opens the native Rename & Alias dialog for Java clients.
     */
    public static void openRenameDialog(Player player, ClaimProfile profile, LandClaimPlugin plugin) {
        if (GeyserHelper.isBedrockPlayer(player)) {
            RenameClaimGUI.openChest(player, profile, plugin);
            return;
        }

        ConfigManager cm = plugin.getConfigManager();
        var config = cm.getRenameClaimConfig();

        ActionButton saveBtn = callbackButton(plugin, player,
                cm.getRawComponent("gui.anvil-save"),
                mm("<color:#A0A0A0>Save name and owner alias"), 110, (view, aud) -> {
                    String newName = view.getText("claim_name");
                    String newAlias = view.getText("owner_alias");
                    boolean changed = false;

                    if (newName != null) {
                        newName = newName.trim();
                        if (!newName.isEmpty() && !newName.equals(profile.getName())) {
                            if (!CLAIM_NAME_PATTERN.matcher(newName).matches()) {
                                player.sendMessage(cm.getMessage("claim-name-invalid"));
                                openRenameDialog(player, profile, plugin);
                                return;
                            }
                            if (cm.isBannedClaimName(newName)) {
                                player.sendMessage(cm.getMessage("banned-claim-name"));
                                openRenameDialog(player, profile, plugin);
                                return;
                            }
                            ClaimProfile conflict = plugin.getClaimManager().getProfileByName(newName);
                            if (conflict != null && !conflict.getProfileId().equals(profile.getProfileId())) {
                                player.sendMessage(cm.getMessage("name-already-in-use"));
                                openRenameDialog(player, profile, plugin);
                                return;
                            }
                            profile.setName(newName);
                            player.sendMessage(cm.getMessage("claim-renamed", "<name>", newName));
                            changed = true;
                        }
                    }

                    if (newAlias != null) {
                        String trimmed = newAlias.trim();
                        String prev = profile.getOwnerAlias() != null ? profile.getOwnerAlias() : "";
                        if (trimmed.equalsIgnoreCase("reset") || trimmed.isEmpty()) {
                            if (!prev.isEmpty()) {
                                profile.setOwnerAlias(null);
                                player.sendMessage(cm.getMessage("profile.owner-alias-reset"));
                                changed = true;
                            }
                        } else if (!trimmed.equals(prev)) {
                            profile.setOwnerAlias(trimmed);
                            player.sendMessage(cm.getMessage("profile.owner-alias-set", "<alias>", trimmed));
                            changed = true;
                        }
                    }

                    if (changed) {
                        plugin.getClaimManager().saveAndSync(profile);
                        plugin.getHookManager().refreshMapHooks();
                    }
                    openClaimSettings(player, profile, plugin);
                });

        ActionButton resetBtn = callbackButton(plugin, player,
                mm("<color:#E2B700>Reset Claim Name"),
                mm("<color:#A0A0A0>Restore default player claim name"), 130,
                (v, a) -> confirm(plugin, player,
                        cm.getRawTemplate("gui.confirm-reset-claim-name"),
                        "",
                        () -> {
                            String defaultName = PlayerLookup.resolveName(profile.getOwnerId());
                            String resetName = defaultName + "'s Claim";
                            profile.setName(resetName);
                            plugin.getClaimManager().saveAndSync(profile);
                            plugin.getHookManager().refreshMapHooks();
                            player.sendMessage(cm.getMessage("claim-renamed", "<name>", resetName));
                            openClaimSettings(player, profile, plugin);
                        },
                        () -> openRenameDialog(player, profile, plugin)));

        ActionButton backBtn = callbackButton(plugin, player,
                mm(config.back.name), loreToTooltip(config.back.lore), 110,
                (v, a) -> openClaimSettings(player, profile, plugin));

        String currentAlias = profile.getOwnerAlias() != null ? profile.getOwnerAlias() : "";

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(mm(config.title))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .inputs(List.of(
                                DialogInput.text("claim_name", mm("<color:#00E262>Claim Name"))
                                        .initial(profile.getName() != null ? profile.getName() : "")
                                        .maxLength(32)
                                        .width(240)
                                        .build(),
                                DialogInput.text("owner_alias", mm("<color:#FFFFFF>Owner Alias <color:#A0A0A0>(blank = reset)"))
                                        .initial(currentAlias)
                                        .maxLength(32)
                                        .width(240)
                                        .build()))
                        .build())
                .type(DialogType.multiAction(List.of(saveBtn, resetBtn))
                        .columns(2)
                        .exitAction(backBtn)
                        .build()));

        showDialog(player, dialog);
    }

    /**
     * Opens the native Territory Titles dialog for Java clients.
     */
    public static void openTitleSettings(Player player, ClaimProfile profile, LandClaimPlugin plugin) {
        if (GeyserHelper.isBedrockPlayer(player)) {
            TitleToggleGUI.openChest(player, profile, plugin);
            return;
        }

        ConfigManager cm = plugin.getConfigManager();
        TitleSettingsConfig config = cm.getTitleSettingsConfig();
        boolean enterIsSub = "SUBTITLE".equalsIgnoreCase(profile.getEnterTitleMode());
        boolean leaveIsSub = "SUBTITLE".equalsIgnoreCase(profile.getLeaveTitleMode());

        ActionButton saveBtn = callbackButton(plugin, player,
                cm.getRawComponent("gui.anvil-save"),
                mm("<color:#A0A0A0>Save title text and display modes"), 120, (view, aud) -> {
                    Boolean enabled = view.getBoolean("enabled");
                    if (enabled != null) {
                        profile.setEnterTitleEnabled(enabled);
                    }
                    String enterText = view.getText("enter_text");
                    if (enterText != null && !enterText.isBlank()) {
                        profile.setEnterTitle(enterText);
                    }
                    String enterMode = view.getText("enter_mode");
                    if (enterMode != null) {
                        profile.setEnterTitleMode(enterMode);
                    }
                    String leaveText = view.getText("leave_text");
                    if (leaveText != null && !leaveText.isBlank()) {
                        profile.setLeaveTitle(leaveText);
                    }
                    String leaveMode = view.getText("leave_mode");
                    if (leaveMode != null) {
                        profile.setLeaveTitleMode(leaveMode);
                    }
                    plugin.getClaimManager().saveAndSync(profile);
                    player.sendMessage(cm.getMessage("titles.title-updated"));
                    openClaimSettings(player, profile, plugin);
                });

        ActionButton backBtn = callbackButton(plugin, player,
                mm(config.back.name), loreToTooltip(config.back.lore), 120,
                (v, a) -> openClaimSettings(player, profile, plugin));

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(mm(config.title))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .inputs(List.of(
                                DialogInput.bool("enabled", mm("<color:#00E262>Enable Enter & Exit Titles"))
                                        .initial(profile.isEnterTitleEnabled())
                                        .build(),
                                DialogInput.text("enter_text", mm("<color:#00E262>Entry Title Text"))
                                        .initial(profile.getEnterTitle() != null ? profile.getEnterTitle() : "")
                                        .maxLength(128)
                                        .width(260)
                                        .build(),
                                DialogInput.singleOption("enter_mode", mm("<color:#A0A0A0>Entry Slot"), List.of(
                                        SingleOptionDialogInput.OptionEntry.create("TITLE", mm("<color:#FFFFFF>Title"), !enterIsSub),
                                        SingleOptionDialogInput.OptionEntry.create("SUBTITLE", mm("<color:#00E262>Subtitle"), enterIsSub)))
                                        .width(160)
                                        .build(),
                                DialogInput.text("leave_text", mm("<color:#FFFFFF>Exit Title Text"))
                                        .initial(profile.getLeaveTitle() != null ? profile.getLeaveTitle() : "")
                                        .maxLength(128)
                                        .width(260)
                                        .build(),
                                DialogInput.singleOption("leave_mode", mm("<color:#A0A0A0>Exit Slot"), List.of(
                                        SingleOptionDialogInput.OptionEntry.create("TITLE", mm("<color:#FFFFFF>Title"), !leaveIsSub),
                                        SingleOptionDialogInput.OptionEntry.create("SUBTITLE", mm("<color:#00E262>Subtitle"), leaveIsSub)))
                                        .width(160)
                                        .build()))
                        .build())
                .type(DialogType.confirmation(saveBtn, backBtn)));

        showDialog(player, dialog);
    }

    /**
     * Opens the native Role Setup dialog for Java clients.
     */
    public static void openRoleSetup(Player player, ClaimProfile profile, LandClaimPlugin plugin, Role role) {
        if (GeyserHelper.isBedrockPlayer(player)) {
            RoleSetupGUI.openChest(player, profile, plugin, role);
            return;
        }

        ConfigManager cm = plugin.getConfigManager();
        var config = cm.getRoleSetupConfig();
        boolean isNew = (role == null);
        Role workingRole = isNew
                ? new Role(UUID.randomUUID(), profile.getProfileId(), "NewRole", 0)
                : role;
        String originalName = workingRole.getName();
        boolean isDefault = originalName.equalsIgnoreCase("Member")
                || originalName.equalsIgnoreCase("CoOwner");

        List<DialogInput> inputs = new ArrayList<>();
        if (!isDefault) {
            inputs.add(DialogInput.text("role_name", mm("<color:#00E262>Role Name"))
                    .initial(originalName)
                    .maxLength(24)
                    .width(220)
                    .build());
        }
        inputs.add(DialogInput.text("role_priority", mm("<color:#E2B700>Priority <color:#A0A0A0>(number)"))
                .initial(String.valueOf(workingRole.getPriority()))
                .maxLength(8)
                .width(140)
                .build());

        ActionButton permsBtn = callbackButton(plugin, player,
                mm(config.permissions.name), loreToTooltip(config.permissions.lore), 140, (view, aud) -> {
                    if (!applyRoleInputs(view, player, profile, workingRole, originalName, isDefault, cm, false)) {
                        openRoleSetup(player, profile, plugin, workingRole);
                        return;
                    }
                    RoleEditGUI.open(player, profile, plugin, workingRole, isNew);
                });

        ActionButton saveBtn = callbackButton(plugin, player,
                mm(config.saveExit.name), loreToTooltip(config.saveExit.lore), 140, (view, aud) -> {
                    if (!applyRoleInputs(view, player, profile, workingRole, originalName, isDefault, cm, true)) {
                        openRoleSetup(player, profile, plugin, workingRole);
                        return;
                    }
                    plugin.getCacheManager().getProfileCache().put(profile.getProfileId(), profile);
                    plugin.getClaimManager().saveAndSync(profile);
                    player.sendMessage(cm.getMessage("gui.role-saved"));
                    RoleManagementGUI.open(player, profile, plugin);
                });

        ActionButton cancelBtn = callbackButton(plugin, player,
                mm(config.back.name), loreToTooltip(config.back.lore), 140,
                (v, a) -> RoleManagementGUI.open(player, profile, plugin));

        String header = isDefault
                ? "<color:#A0A0A0>Editing built-in role <color:#00E262>" + originalName
                : "<color:#A0A0A0>Configure role name, hierarchy priority, and permission flags";

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(mm(config.title))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(mm(header))))
                        .inputs(inputs)
                        .build())
                .type(DialogType.multiAction(List.of(permsBtn, saveBtn))
                        .columns(2)
                        .exitAction(cancelBtn)
                        .build()));

        showDialog(player, dialog);
    }

    private static boolean applyRoleInputs(io.papermc.paper.dialog.DialogResponseView view, Player player,
            ClaimProfile profile, Role workingRole, String originalName, boolean isDefault,
            ConfigManager cm, boolean commitToProfile) {
        if (!isDefault) {
            String rawName = view.getText("role_name");
            if (rawName != null) {
                String cleanName = rawName.trim();
                if (!ROLE_NAME_PATTERN.matcher(cleanName).matches()
                        || cleanName.equalsIgnoreCase("Member")
                        || cleanName.equalsIgnoreCase("CoOwner")) {
                    player.sendMessage(cm.getMessage("gui.role-name-invalid"));
                    return false;
                }
                if (commitToProfile && !originalName.equalsIgnoreCase(cleanName)) {
                    profile.removeRole(originalName);
                    for (Map.Entry<UUID, String> entry : new ArrayList<>(profile.getMemberRoles().entrySet())) {
                        if (entry.getValue().equalsIgnoreCase(originalName)) {
                            profile.setMemberRole(entry.getKey(), cleanName);
                        }
                    }
                }
                workingRole.setName(cleanName);
            }
        }

        String rawPrio = view.getText("role_priority");
        if (rawPrio != null && !rawPrio.isBlank()) {
            try {
                workingRole.setPriority(Integer.parseInt(rawPrio.trim()));
            } catch (NumberFormatException ex) {
                player.sendMessage(cm.getMessage("gui.role-priority-invalid"));
                return false;
            }
        }

        if (commitToProfile) {
            profile.addRole(workingRole);
        }
        return true;
    }

    private static void openChestConfirmFallback(LandClaimPlugin plugin, Player player, String titleRaw,
            Runnable onConfirm, Runnable onCancel) {
        ConfigManager cm = plugin.getConfigManager();
        String[] structure = {
                "B B B B B B B B B",
                "B B Y B B B N B B",
                "B B B B B B B B B"
        };
        Map<Character, SlotDefinition> ingredients = new HashMap<>();
        ingredients.put('B', GuiHelper.buildSlot("GRAY_STAINED_GLASS_PANE", " ", List.of()));
        ingredients.put('Y', GuiHelper.buildSlot("LIME_WOOL",
                cm.getRawTemplate("gui.confirm-yes-name"),
                List.of(cm.getRawTemplate("gui.confirm-yes-lore")), (p, e) -> {
                    p.closeInventory();
                    onConfirm.run();
                }));
        ingredients.put('N', GuiHelper.buildSlot("RED_WOOL",
                cm.getRawTemplate("gui.confirm-no-name"),
                List.of(cm.getRawTemplate("gui.confirm-no-lore")), (p, e) -> {
                    p.closeInventory();
                    if (onCancel != null) onCancel.run();
                }));

        CustomGui gui = new CustomGui(mm(titleRaw), 3);
        gui.fillFromStructure(structure, ingredients);
        gui.open(player);
    }

    private static void showDialog(Player player, Dialog dialog) {
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof CustomGui) {
            player.closeInventory();
        }
        player.showDialog(dialog);
    }

    private static ActionButton callbackButton(LandClaimPlugin plugin, Player player,
            Component label, Component tooltip, int width, DialogActionCallback callback) {
        ActionButton.Builder builder = ActionButton.builder(label)
                .width(width)
                .action(DialogAction.customClick(
                        (view, audience) -> FoliaScheduler.runForPlayer(plugin, player, () -> callback.accept(view, audience)),
                        SINGLE_USE));
        if (tooltip != null && !tooltip.equals(Component.empty())) {
            builder.tooltip(tooltip);
        }
        return builder.build();
    }

    private static Component mm(String raw) {
        return raw == null || raw.isEmpty() ? Component.empty() : GuiHelper.MM.deserialize(raw);
    }

    private static Component loreToTooltip(List<String> lore) {
        if (lore == null || lore.isEmpty()) return null;
        return mm(String.join("\n", lore));
    }

    private static String plain(String miniMessage) {
        if (miniMessage == null || miniMessage.isEmpty()) return "";
        return PLAIN.serialize(GuiHelper.MM.deserialize(miniMessage));
    }
}
