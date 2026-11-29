package org.ayosynk.landClaimPlugin.managers;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.ayosynk.landClaimPlugin.LandClaimPlugin;
import org.ayosynk.landClaimPlugin.config.PluginConfig;
import org.ayosynk.landClaimPlugin.map.TerritoryMapRenderer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import io.papermc.paper.datacomponent.item.MapId;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

public class MinimapManager {

    private final LandClaimPlugin plugin;
    private final NamespacedKey mapKey;
    private final TerritoryMapRenderer renderer;
    private MapView mapView;

    public MinimapManager(LandClaimPlugin plugin) {
        this.plugin = plugin;
        this.mapKey = new NamespacedKey(plugin, "territory_map");
        this.renderer = new TerritoryMapRenderer(plugin);
        initMapView();
    }

    public void initMapView() {
        PluginConfig.MinimapConfig config = plugin.getConfigManager().getPluginConfig().minimap;
        if (!config.enabled) return;

        World world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        if (world == null) return;

        if (config.mapId >= 0) {
            mapView = Bukkit.getMap(config.mapId);
        }

        if (mapView == null) {
            mapView = Bukkit.createMap(world);
            config.mapId = mapView.getId();
            plugin.getConfigManager().getPluginConfig().save();
        }

        mapView.setTrackingPosition(false);
        mapView.setUnlimitedTracking(false);
        mapView.setScale(MapView.Scale.CLOSE);
        mapView.getRenderers().clear();
        mapView.addRenderer(renderer);
    }

    public ItemStack createMinimapItem(Player player) {
        if (mapView == null) {
            initMapView();
        }

        ItemStack mapItem = new ItemStack(Material.FILLED_MAP);
        if (mapView != null) {
            mapItem.setData(DataComponentTypes.MAP_ID, MapId.mapId(mapView.getId()));
        }

        PluginConfig.MinimapConfig config = plugin.getConfigManager().getPluginConfig().minimap;
        mapItem.setData(DataComponentTypes.CUSTOM_NAME,
                MiniMessage.miniMessage().deserialize(config.itemName)
                        .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));

        List<Component> lore = new ArrayList<>();
        for (String line : config.itemLore) {
            lore.add(MiniMessage.miniMessage().deserialize(line)
                    .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        }
        mapItem.setData(DataComponentTypes.LORE, ItemLore.lore(lore));
        mapItem.setData(DataComponentTypes.TOOLTIP_DISPLAY, TooltipDisplay.tooltipDisplay()
                .addHiddenComponents(DataComponentTypes.MAP_ID)
                .build());
        mapItem.editPersistentDataContainer(pdc -> pdc.set(mapKey, PersistentDataType.BYTE, (byte) 1));
        return mapItem;
    }

    public boolean isMinimapItem(ItemStack item) {
        if (item == null || item.getType() != Material.FILLED_MAP) {
            return false;
        }
        return item.getPersistentDataContainer().has(mapKey, PersistentDataType.BYTE);
    }

    public void giveOrOpenMinimap(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isMinimapItem(item)) {
                player.sendMessage(plugin.getConfigManager().getMessage("minimap.already-owned"));
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
                return;
            }
        }

        ItemStack mapItem = createMinimapItem(player);
        if (player.getInventory().getItemInOffHand().getType() == Material.AIR) {
            player.getInventory().setItemInOffHand(mapItem);
        } else {
            player.getInventory().addItem(mapItem);
        }

        player.sendMessage(plugin.getConfigManager().getMessage("minimap.received"));
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 1.0f, 1.0f);
    }

    public void toggleZoom(Player player) {
        TerritoryMapRenderer.ZoomLevel newZoom = renderer.toggleZoom(player.getUniqueId());
        String modeKey = newZoom == TerritoryMapRenderer.ZoomLevel.OVERVIEW ? "minimap.zoom-overview" : "minimap.zoom-close";
        String modeName = plugin.getConfigManager().getRawTemplate(modeKey);
        player.sendActionBar(plugin.getConfigManager().getRawComponent("minimap.zoom-changed", "<mode>", modeName));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, newZoom == TerritoryMapRenderer.ZoomLevel.OVERVIEW ? 1.0f : 1.5f);
    }

    public TerritoryMapRenderer getRenderer() {
        return renderer;
    }
}
