package de.omegazirkel.risingworld.stargate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

import de.omegazirkel.risingworld.tools.ui.AssetManager;
import de.omegazirkel.risingworld.tools.ui.MenuItem;
import de.omegazirkel.risingworld.tools.ui.PluginInfoStatusProviders;
import de.omegazirkel.risingworld.tools.ui.PluginMenuManager;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.stargate.sector.GatePlacementService;
import de.omegazirkel.risingworld.stargate.visual.PlatformType;
import net.risingworld.api.Plugin;
import net.risingworld.api.objects.Player;
import net.risingworld.api.ui.MessageBoxButtons;

public class PluginGUI {
    private static PluginGUI instance = null;
    private String pluginName;
    private GatePlacementService placement;
    private final Map<String, Object> deletePrompts = new HashMap<>();

    public void dismissDeletePrompt(Player player) {
        if (deletePrompts.remove(player.getUID()) != null && player.isConnected())
            player.closeAllActiveUIWindows();
    }

    public void disconnect(Player player) {
        deletePrompts.remove(player.getUID());
    }

    private PluginGUI() {

    }

    public static PluginGUI getInstance(Plugin p) {

        AssetManager.loadIconFromPlugin(p, "oz-stargate");
        AssetManager.loadIconFromPlugin(p, "stargate-gate-dhd");
        AssetManager.loadIconFromPlugin(p, "stargate-gate");
        AssetManager.loadIconFromPlugin(p, "stargate-dhd");
        for (String action : List.of("rename", "alias", "entry", "spawn", "copy", "address",
                "share", "dial", "discover", "share-world", "unshare-world", "network", "legend", "star", "admin-eye", "faction")) {
            AssetManager.loadIconFromPlugin(p, "stargate-dhd-" + action);
        }
        AssetManager.loadIconFromPlugin(p, "stargate-delete");
        AssetManager.loadIconFromPlugin(p, "stargate-platforms");
        for (PlatformType type : PlatformType.values())
            AssetManager.loadIconFromPlugin(p, platformIcon(type));
        PluginGUI gui = getInstance();
        gui.pluginName = p.getDescription("name");
        return gui;
    }

    public static PluginGUI getInstance() {
        if (instance == null) {
            instance = new PluginGUI();
        }
        return instance;
    }

    public void openMainMenu(Player uiPlayer) {
        List<MenuItem> menuItems = new ArrayList<>();
        if (uiPlayer.isAdmin() && placement != null) {
            I18n i18n = I18n.getInstance(pluginName);
            menuItems.add(new MenuItem(pluginName, "stargate-gate-dhd", i18n.get("tc.stargate.menu.place_gate_dhd", uiPlayer), player -> {
                player.hideRadialMenu(true);
                placement.placeGate(player, true);
            }));
            menuItems.add(new MenuItem(pluginName, "stargate-gate", i18n.get("tc.stargate.menu.place_gate", uiPlayer), player -> {
                player.hideRadialMenu(true);
                placement.placeGate(player, false);
            }));
            menuItems.add(new MenuItem(pluginName, "stargate-platforms",
                    i18n.get("tc.stargate.menu.platforms", uiPlayer), this::openPlatformMenu));
            if (placement.hasGateHere(uiPlayer)) {
                menuItems.add(new MenuItem(pluginName, "stargate-dhd",
                        i18n.get("tc.stargate.menu.place_dhd", uiPlayer), player -> {
                        player.hideRadialMenu(true);
                        placement.placeDhd(player);
                        }));
                menuItems.add(new MenuItem(pluginName, "stargate-delete",
                        i18n.get("tc.stargate.menu.delete_gate_dhd", uiPlayer), player -> {
                    player.hideRadialMenu(true);
                    String id = placement.gateHere(player);
                    if (id == null) return;
                    Object prompt = new Object();
                    deletePrompts.put(player.getUID(), prompt);
                    player.showMessageBox(MessageBoxButtons.Yes_No,
                            i18n.get("tc.stargate.menu.delete_confirm_title", player),
                            i18n.get("tc.stargate.menu.delete_confirm_body", player).replace("PH_GATE", placement.gateLabel(player, id)),
                            0, answer -> {
                                if (deletePrompts.remove(player.getUID(), prompt) && answer == 0)
                                    placement.removeGate(player, id);
                            });
                }));
            }
        }
        menuItems.add(new MenuItem(pluginName, "info-status", I18n.getInstance(pluginName).get("tc.stargate.menu.info", uiPlayer), player -> {
            player.hideRadialMenu(true);
            PluginInfoStatusProviders.show(player, pluginName);
        }));
        menuItems.add(MenuItem.closeMenu(uiPlayer));
        PluginMenuManager.showMenu(uiPlayer, menuItems);
    }

    public void setPlacement(GatePlacementService placement) { this.placement = placement; }

    private void openPlatformMenu(Player player) {
        if (!player.isAdmin() || placement == null) return;
        I18n i18n = I18n.getInstance(pluginName);
        List<MenuItem> items = new ArrayList<>();
        for (PlatformType type : PlatformType.values()) {
            items.add(new MenuItem(pluginName, platformIcon(type),
                    i18n.get("tc.stargate.menu.platform_" + type.key(), player), selected -> {
                selected.hideRadialMenu(true);
                placement.placePlatform(selected, type);
            }));
        }
        items.add(new MenuItem(pluginName, "oz-stargate", i18n.get("tc.stargate.menu.back", player),
                this::openMainMenu));
        items.add(MenuItem.closeMenu(player));
        PluginMenuManager.showMenu(player, items);
    }

    private static String platformIcon(PlatformType type) {
        return "stargate-platform-" + type.key().replace('_', '-');
    }

}
