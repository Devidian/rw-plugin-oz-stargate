package de.omegazirkel.risingworld.stargate.ui;

import java.util.Locale;
import java.util.function.Consumer;

import de.omegazirkel.risingworld.OZTools;
import de.omegazirkel.risingworld.tools.ui.BasePlayerPluginSettingsPanel;
import de.omegazirkel.risingworld.tools.ui.InventoryOverlayPanel;
import de.omegazirkel.risingworld.tools.ui.OZUIElement;
import de.omegazirkel.risingworld.tools.ui.PlayerPluginSettings;
import de.omegazirkel.risingworld.tools.ui.PluginShortcutVisibility;
import net.risingworld.api.objects.Player;
import de.omegazirkel.risingworld.stargate.audio.GateAudioService;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.PlayerSettings;
import de.omegazirkel.risingworld.tools.ui.AdvancedButton;
import de.omegazirkel.risingworld.tools.ui.AdvancedButtonFactory;
import net.risingworld.api.ui.UIElement;
import net.risingworld.api.ui.style.Pivot;
import net.risingworld.api.ui.style.Position;
import net.risingworld.api.ui.style.Unit;

public class StargatePlayerPluginSettings extends PlayerPluginSettings {
    private static final String STREAMER_MODE_KEY = "oz.stargate.streamerMode";
    private static final String TRAVEL_SCREEN_MODE_KEY = "oz.stargate.travelScreenMode";
    private static final String TRAVEL_SCREEN_DISABLED_KEY = "oz.stargate.travelScreenDisabled";
    public static final String ADDRESS_MODE_KEY = "oz.stargate.dhdAddressMode";
    public static final String NETWORK_FILTER_KEY = "oz.stargate.dhdShowNetwork";
    public static final String ADDRESS_ALIASES = "ALIASES";
    public static final String ADDRESS_OWN = "OWN";
    public static final String ADDRESS_LOCAL = "LOCAL";
    public static final String ADDRESS_NETWORK = "NETWORK";

    private final Consumer<Player> streamerModeChanged;

    public static boolean streamerMode(Player player) {
        var settings = OZTools.playerSettings();
        return player != null && settings != null && storedStreamerMode(settings, player.getDbID());
    }

    static boolean storedStreamerMode(PlayerSettings settings, int playerId) {
        return settings.getBoolean(playerId, STREAMER_MODE_KEY).orElse(false);
    }

    static void setStoredStreamerMode(PlayerSettings settings, int playerId, boolean enabled) {
        settings.setBoolean(playerId, STREAMER_MODE_KEY, enabled);
    }

    public static String addressMode(Player player) {
        if (player == null || OZTools.playerSettings() == null) return ADDRESS_ALIASES;
        String value = OZTools.playerSettings().getString(player.getDbID(), ADDRESS_MODE_KEY).orElse(ADDRESS_ALIASES);
        return switch (value) {
            case ADDRESS_LOCAL, ADDRESS_NETWORK, ADDRESS_OWN -> value;
            default -> ADDRESS_ALIASES;
        };
    }

    public static TravelScreenMode travelScreenMode(Player player) {
        var settings = OZTools.playerSettings();
        if (player == null || settings == null) return TravelScreenMode.VIDEO;
        return storedTravelScreenMode(settings, player.getDbID());
    }

    static TravelScreenMode storedTravelScreenMode(PlayerSettings settings, int playerId) {
        TravelScreenMode saved = TravelScreenMode.fromValue(
                settings.getString(playerId, TRAVEL_SCREEN_MODE_KEY).orElse(null), null);
        if (saved != null) return saved;
        return settings.getBoolean(playerId, TRAVEL_SCREEN_DISABLED_KEY).orElse(false)
                ? TravelScreenMode.OFF : TravelScreenMode.VIDEO;
    }

    private static final String LEGACY = "oz.stargate.legacyDhd";
    private static final String WORLD_LIST = "oz.stargate.dhdWorldList";

    public static boolean legacyDhd(Player player) {
        return OZTools.playerSettings() != null
                && OZTools.playerSettings().getBoolean(player.getDbID(), LEGACY).orElse(false);
    }

    public static boolean worldList(Player player) {
        return OZTools.playerSettings() == null
                || OZTools.playerSettings().getBoolean(player.getDbID(), WORLD_LIST).orElse(true);
    }

    public static void setWorldList(Player player, boolean visible) {
        if (OZTools.playerSettings() != null)
            OZTools.playerSettings().setBoolean(player.getDbID(), WORLD_LIST, visible);
    }

    private static final String ALL_LOCAL = "oz.stargate.dhdShowAllLocal";

    public static boolean showAllLocal(Player player) {
        var settings = OZTools.playerSettings();
        return player.isAdmin() && settings != null && settings.getBoolean(player.getDbID(), ALL_LOCAL).orElse(false);
    }

    public static boolean showNetworkGates(Player player) {
        return player == null || OZTools.playerSettings() == null
                || OZTools.playerSettings().getBoolean(player.getDbID(), NETWORK_FILTER_KEY).orElse(true);
    }

    public static void setShowNetworkGates(Player player, boolean showNetwork) {
        if (player != null && OZTools.playerSettings() != null)
            OZTools.playerSettings().setBoolean(player.getDbID(), NETWORK_FILTER_KEY, showNetwork);
    }

    public StargatePlayerPluginSettings(String pluginLabel, String pluginVersion, Consumer<Player> streamerModeChanged) {
        this.streamerModeChanged = streamerModeChanged;
        this.pluginLabel = pluginLabel;
        this.pluginVersion = pluginVersion;
    }

    public boolean shortcutVisible(Player player) {
        var settings = OZTools.playerSettings();
        return player != null && settings != null
                && settings.getBoolean(player.getDbID(),
                        PluginShortcutVisibility.playerSettingKey(pluginLabel)).orElse(false);
    }

    public boolean debugMessagesVisible(Player player) {
        return StargateChat.debugEnabled(player);
    }

    @Override
    public BasePlayerPluginSettingsPanel createPlayerPluginSettingsUIElement(Player uiPlayer) {
        return new BasePlayerPluginSettingsPanel(uiPlayer, pluginLabel) {

            @Override
            protected void redrawContent() {
                flexWrapper.removeAllChilds();
                OZUIElement setting = defaultSettingsContainer();
                setting.addChild(defaultSettingsLabel(I18n.getInstance(pluginLabel)
                        .get("tc.shortcut.visible", uiPlayer)));
                setting.addChild(switchButtons(uiPlayer, shortcutVisible(uiPlayer), event -> {
                    if (OZTools.playerSettings() != null) {
                        OZTools.playerSettings().setBoolean(uiPlayer.getDbID(),
                                PluginShortcutVisibility.playerSettingKey(pluginLabel), !shortcutVisible(uiPlayer));
                    }
                    InventoryOverlayPanel.refreshAllVisible();
                    redrawContent();
                }));
                flexWrapper.addChild(setting);
                OZUIElement debugSetting = defaultSettingsContainer();
                debugSetting.addChild(defaultSettingsLabel(I18n.getInstance(pluginLabel)
                        .get("tc.settings.debug_messages", uiPlayer)));
                debugSetting.addChild(switchButtons(uiPlayer, debugMessagesVisible(uiPlayer), event -> {
                    if (OZTools.playerSettings() != null) {
                        OZTools.playerSettings().setBoolean(uiPlayer.getDbID(),
                                StargateChat.DEBUG_SETTING, !debugMessagesVisible(uiPlayer));
                    }
                    redrawContent();
                }));
                flexWrapper.addChild(debugSetting);
                OZUIElement audioSetting = defaultSettingsContainer();
                audioSetting.addChild(defaultSettingsLabel(I18n.getInstance(pluginLabel)
                        .get("tc.settings.audio_enabled", uiPlayer)));
                audioSetting.addChild(switchButtons(uiPlayer, GateAudioService.enabled(uiPlayer), event -> {
                    if (OZTools.playerSettings() != null) OZTools.playerSettings().setBoolean(uiPlayer.getDbID(),
                            GateAudioService.PLAYER_ENABLED_KEY, !GateAudioService.enabled(uiPlayer));
                    redrawContent();
                }));
                flexWrapper.addChild(audioSetting);
                flexWrapper.addChild(choiceSetting(uiPlayer, "tc.settings.travel_screen.label",
                        "tc.settings.travel_screen.", TRAVEL_SCREEN_MODE_KEY, travelScreenMode(uiPlayer).name(),
                        TravelScreenMode.VIDEO.name(), TravelScreenMode.IMAGE.name(), TravelScreenMode.OFF.name()));
                OZUIElement legacy = defaultSettingsContainer();
                legacy.addChild(defaultSettingsLabel(I18n.getInstance(pluginLabel).get("tc.stargate.dhd.legacy", uiPlayer)));
                legacy.addChild(switchButtons(uiPlayer, legacyDhd(uiPlayer), event -> {
                    if (OZTools.playerSettings() != null)
                        OZTools.playerSettings().setBoolean(uiPlayer.getDbID(), LEGACY, !legacyDhd(uiPlayer));
                    redrawContent();
                }));
                flexWrapper.addChild(legacy);
                OZUIElement worlds = defaultSettingsContainer();
                worlds.addChild(defaultSettingsLabel(I18n.getInstance(pluginLabel).get("tc.stargate.dhd.worlds", uiPlayer)));
                worlds.addChild(switchButtons(uiPlayer, worldList(uiPlayer), event -> {
                    setWorldList(uiPlayer, !worldList(uiPlayer));
                    redrawContent();
                }));
                flexWrapper.addChild(worlds);
                if (uiPlayer.isAdmin()) {
                    OZUIElement local = defaultSettingsContainer();
                    local.addChild(defaultSettingsLabel(I18n.getInstance(pluginLabel).get("tc.stargate.dhd.all_local", uiPlayer)));
                    local.addChild(switchButtons(uiPlayer, showAllLocal(uiPlayer), event -> {
                        var settings = OZTools.playerSettings();
                        if (uiPlayer.isAdmin() && settings != null)
                            settings.setBoolean(uiPlayer.getDbID(), ALL_LOCAL, !showAllLocal(uiPlayer));
                        redrawContent();
                    }));
                    flexWrapper.addChild(local);
                }
                OZUIElement streamerSetting = defaultSettingsContainer();
                streamerSetting.addChild(defaultSettingsLabel(I18n.getInstance(pluginLabel)
                        .get("tc.settings.streamer_mode", uiPlayer)));
                streamerSetting.addChild(switchButtons(uiPlayer, streamerMode(uiPlayer), event -> {
                    var settings = OZTools.playerSettings();
                    if (settings == null) return;
                    int playerId = uiPlayer.getDbID();
                    setStoredStreamerMode(settings, playerId, !storedStreamerMode(settings, playerId));
                    streamerModeChanged.accept(uiPlayer);
                    redrawContent();
                }));
                flexWrapper.addChild(streamerSetting);
                flexWrapper.addChild(choiceSetting(uiPlayer, "tc.stargate.player.address_mode",
                        "tc.stargate.player.address_", ADDRESS_MODE_KEY, addressMode(uiPlayer),
                        ADDRESS_OWN, ADDRESS_ALIASES, ADDRESS_LOCAL, ADDRESS_NETWORK));
            }

            private OZUIElement choiceSetting(Player player, String labelKey, String labelPrefix,
                    String settingKey, String selected, String... values) {
                OZUIElement row = defaultSettingsContainer();
                I18n language = I18n.getInstance(pluginLabel);
                row.addChild(defaultSettingsLabel(language.get(labelKey, player)));
                UIElement choices = new UIElement();
                choices.setPivot(Pivot.LowerLeft);
                choices.setPosition(0, 100, true);
                choices.style.width.set(100, Unit.Percent);
                choices.style.height.set(38, Unit.Pixel);
                float width = 100f / values.length;
                for (int i = 0; i < values.length; i++) {
                    String value = values[i];
                    String label = language.get(labelPrefix + value.toLowerCase(Locale.ROOT), player);
                    AdvancedButton choice = AdvancedButtonFactory.defaultButton(label, event -> {
                        if (OZTools.playerSettings() != null) {
                            OZTools.playerSettings().setString(player.getDbID(), settingKey, value);
                        }
                        redrawContent();
                    });
                    choice.setPivot(Pivot.UpperLeft);
                    choice.style.position.set(Position.Absolute);
                    choice.style.left.set(i * width, Unit.Percent);
                    choice.style.width.set(width - 1, Unit.Percent);
                    choice.style.height.set(30, Unit.Pixel);
                    choice.setBorderColor(value.equals(selected) ? 0x286B43FF : 0x7A5D2AFF);
                    choices.addChild(choice);
                }
                row.addChild(choices);
                return row;
            }

        };
    }

}
