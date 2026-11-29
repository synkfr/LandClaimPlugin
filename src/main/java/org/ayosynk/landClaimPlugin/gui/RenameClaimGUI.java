package org.ayosynk.landClaimPlugin.gui;

import org.ayosynk.landClaimPlugin.gui.dialog.ClaimDialogs;
import org.ayosynk.landClaimPlugin.util.FoliaScheduler;
import org.ayosynk.landClaimPlugin.util.GeyserHelper;
import org.ayosynk.landClaimPlugin.util.PlayerLookup;
import net.kyori.adventure.text.Component;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.config.menus.RenameClaimConfig;
import org.ayosynk.landClaimPlugin.gui.framework.CustomGui;
import org.ayosynk.landClaimPlugin.gui.framework.SlotDefinition;
import org.ayosynk.landClaimPlugin.models.ClaimProfile;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

public class RenameClaimGUI {

        private static final Pattern NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9 ]{3,32}$");

        public static void open(Player player, ClaimProfile profile, LandClaimPlugin plugin) {
                if (!GeyserHelper.isBedrockPlayer(player)) {
                        ClaimDialogs.openRenameDialog(player, profile, plugin);
                        return;
                }
                openChest(player, profile, plugin);
        }

        public static void openChest(Player player, ClaimProfile profile, LandClaimPlugin plugin) {
                RenameClaimConfig config = plugin.getConfigManager().getRenameClaimConfig();

                String[] structure = {
                                "O O B B B B B O O",
                                "O B C B R B A B O",
                                "B B B B B B B B B",
                                "S S S S < S S S S"
                };

                Map<Character, SlotDefinition> ingredients = new HashMap<>();
                ingredients.put('O', GuiHelper.buildSlot(config.outerFrame.material, config.outerFrame.name,
                                config.outerFrame.lore));
                ingredients.put('B', GuiHelper.buildSlot(config.background.material, config.background.name,
                                config.background.lore));
                ingredients.put('S', GuiHelper.buildSlot(config.navSpacer.material, config.navSpacer.name,
                                config.navSpacer.lore));

                ingredients.put('C', GuiHelper.buildSlot(config.changeName.material, config.changeName.name,
                                config.changeName.lore, (p, e) -> {
                                        p.closeInventory();
                                        String label = plugin.getConfigManager().getRawTemplate("gui.prompt-rename-claim");
                                        ClaimDialogs.promptText(plugin, p, label, label, profile.getName(), 32, input -> {
                                                FoliaScheduler.runForPlayer(plugin, p, () -> {
                                                        if (!NAME_PATTERN.matcher(input).matches()) {
                                                                p.sendMessage(plugin.getConfigManager().getMessage("claim-name-invalid"));
                                                                RenameClaimGUI.openChest(p, profile, plugin);
                                                                return;
                                                        }
                                                        if (plugin.getConfigManager().isBannedClaimName(input)) {
                                                                p.sendMessage(plugin.getConfigManager().getMessage("banned-claim-name"));
                                                                RenameClaimGUI.openChest(p, profile, plugin);
                                                                return;
                                                        }
                                                        boolean unique = plugin.getClaimManager()
                                                                        .getAllProfiles().stream()
                                                                        .noneMatch(cp -> cp.getName().equalsIgnoreCase(input)
                                                                                        && !cp.getProfileId().equals(profile.getProfileId()));

                                                        if (!unique) {
                                                                p.sendMessage(plugin.getConfigManager().getMessage("name-already-in-use"));
                                                                RenameClaimGUI.openChest(p, profile, plugin);
                                                                return;
                                                        }

                                                        profile.setName(input);
                                                        plugin.getDatabaseManager().getProfileDao().saveProfile(profile);
                                                        p.sendMessage(plugin.getConfigManager().getMessage("claim-renamed", "<name>", input));
                                                        RenameClaimGUI.openChest(p, profile, plugin);
                                                });
                                        }, () -> FoliaScheduler.runForPlayer(plugin, p, () -> {
                                                p.sendMessage(plugin.getConfigManager().getMessage("rename-cancelled"));
                                                RenameClaimGUI.openChest(p, profile, plugin);
                                        }));
                                }));

                ingredients.put('R', GuiHelper.buildSlot(config.resetToDefault.material, config.resetToDefault.name,
                                config.resetToDefault.lore, (p, e) -> {
                                        String defaultName = PlayerLookup.resolveName(profile.getOwnerId()) + "'s Claim";
                                        String finalName = defaultName;
                                        ClaimDialogs.confirm(plugin, p,
                                                        plugin.getConfigManager().getRawTemplate("gui.confirm-reset-claim-name"),
                                                        "",
                                                        () -> {
                                                                profile.setName(finalName);
                                                                plugin.getDatabaseManager().getProfileDao().saveProfile(profile);
                                                                p.sendMessage(plugin.getConfigManager().getMessage("claim-renamed", "<name>", finalName));
                                                                RenameClaimGUI.openChest(p, profile, plugin);
                                                        },
                                                        () -> RenameClaimGUI.openChest(p, profile, plugin));
                                }));

                ingredients.put('A', GuiHelper.buildSlot(config.ownerAlias.material, config.ownerAlias.name,
                                config.ownerAlias.lore, (p, e) -> {
                                        p.closeInventory();
                                        String currentAlias = profile.getOwnerAlias() != null ? profile.getOwnerAlias() : "reset";
                                        String label = plugin.getConfigManager().getRawTemplate("gui.prompt-owner-alias");
                                        ClaimDialogs.promptText(plugin, p, label, label, currentAlias, 32, input -> {
                                                FoliaScheduler.runForPlayer(plugin, p, () -> {
                                                        if (input.isEmpty() || input.equals(currentAlias)) {
                                                                p.sendMessage(plugin.getConfigManager().getMessage("rename-cancelled"));
                                                                RenameClaimGUI.openChest(p, profile, plugin);
                                                                return;
                                                        }

                                                        if (input.equalsIgnoreCase("reset") || input.equalsIgnoreCase("none")) {
                                                                profile.setOwnerAlias(null);
                                                                p.sendMessage(plugin.getConfigManager().getMessage("profile.owner-alias-reset"));
                                                        } else {
                                                                profile.setOwnerAlias(input);
                                                                p.sendMessage(plugin.getConfigManager().getMessage("profile.owner-alias-set", "<alias>", input));
                                                        }

                                                        plugin.getDatabaseManager().getProfileDao().saveProfile(profile);
                                                        RenameClaimGUI.openChest(p, profile, plugin);
                                                });
                                        }, () -> FoliaScheduler.runForPlayer(plugin, p, () -> {
                                                p.sendMessage(plugin.getConfigManager().getMessage("rename-cancelled"));
                                                RenameClaimGUI.openChest(p, profile, plugin);
                                        }));
                                }));

                ingredients.put('<', GuiHelper.buildSlot(config.back.material, config.back.name, config.back.lore,
                                (p, e) -> ClaimSettingsGUI.open(p, profile, plugin)));

                Component title = GuiHelper.MM.deserialize(config.title);
                CustomGui gui = new CustomGui(title, 4);
                gui.fillFromStructure(structure, ingredients);
                gui.open(player);
        }
}
