package de.omegazirkel.risingworld;

import java.nio.file.Path;

import de.omegazirkel.risingworld.stargate.runtime.StargatePluginRuntime;
import de.omegazirkel.risingworld.tools.FileChangeListener;
import de.omegazirkel.risingworld.tools.OZLogger;
import net.risingworld.api.Plugin;
import net.risingworld.api.events.EventMethod;
import net.risingworld.api.events.Listener;
import net.risingworld.api.events.general.HttpRequestEvent;
import net.risingworld.api.events.player.PlayerCommandEvent;
import net.risingworld.api.events.player.PlayerObjectInteractionEvent;
import net.risingworld.api.events.player.PlayerGameObjectInteractionEvent;
import net.risingworld.api.events.player.PlayerDisconnectEvent;
import net.risingworld.api.events.player.PlayerConnectEvent;
import net.risingworld.api.events.player.PlayerPermissionGroupChangeEvent;
import net.risingworld.api.events.player.PlayerChangeGameModeEvent;
import net.risingworld.api.events.player.PlayerSpawnEvent;
import net.risingworld.api.events.player.PlayerRespawnEvent;
import net.risingworld.api.events.player.PlayerChangePositionEvent;

/**
 * Rising World entry point. This is intentionally the plugin's only event
 * listener; all runtime and feature logic is delegated below {@code stargate}.
 */
public class OZStargate extends Plugin implements Listener, FileChangeListener {
    private static final String LOGGER_NAME = "OZStargate";

    private StargatePluginRuntime runtime;

    public static OZLogger logger() {
        return OZLogger.getInstance(LOGGER_NAME);
    }

    @Override
    public void onEnable() {
        runtime = new StargatePluginRuntime(this);
        runtime.enable();
        registerEventListener(this);
    }

    @Override
    public void onDisable() {
        unregisterEventListener(this);
        if (runtime != null) {
            runtime.disable();
        }
    }

    @Override
    public void onSettingsChanged(Path settingsPath) {
        runtime.reloadSettings(settingsPath);
    }

    @EventMethod
    public void onHttpRequest(HttpRequestEvent event) {
        runtime.onHttpRequest(event);
    }

    @EventMethod
    public void onPlayerUIVideo(net.risingworld.api.events.player.ui.PlayerUIVideoEvent event) {
        runtime.events().onPlayerUIVideo(event);
    }

    @EventMethod
    public void onPlayerSoundEnd(net.risingworld.api.events.player.PlayerSoundEndEvent event) {
        runtime.onPlayerSoundEnd(event);
    }

    @EventMethod
    public void onNpcEnterArea(net.risingworld.api.events.npc.NpcEnterAreaEvent event) {
        runtime.events().onNpcEnterArea(event);
    }

    @EventMethod
    public void onNpcLeaveArea(net.risingworld.api.events.npc.NpcLeaveAreaEvent event) {
        runtime.events().onNpcLeaveArea(event);
    }

    @EventMethod
    public void onPlayerChangePosition(PlayerChangePositionEvent event) {
        runtime.events().onPlayerChangePosition(event);
    }

    @EventMethod
    public void onDhdZoom(net.risingworld.api.events.player.ui.PlayerUIZoomViewChangeEvent event) {
        runtime.events().onDhdZoom(event);
    }

    @EventMethod
    public void onPlayerObjectInteraction(PlayerObjectInteractionEvent event) {
        runtime.events().onPlayerObjectInteraction(event);
    }

    @EventMethod
    public void onPlayerGameObjectInteraction(PlayerGameObjectInteractionEvent event) {
        runtime.events().onPlayerGameObjectInteraction(event);
    }

    @EventMethod
    public void onPlayerDisconnect(PlayerDisconnectEvent event) {
        runtime.events().onPlayerDisconnect(event);
    }

    @EventMethod
    public void onPlayerCommand(PlayerCommandEvent event) {
        runtime.events().onPlayerCommand(event);
    }

    @EventMethod
    public void onPlayerRespawnEvent(PlayerRespawnEvent event) {
        runtime.events().onPlayerRespawn(event);
    }

    @EventMethod
    public void onPlayerSpawnEvent(PlayerSpawnEvent event) {
        runtime.events().onPlayerSpawn(event);
    }

    @EventMethod
    public void onPlayerConnect(PlayerConnectEvent event) {
        runtime.events().onPlayerConnect(event);
    }

    @EventMethod
    public void onPlayerPermissionGroupChange(PlayerPermissionGroupChangeEvent event) {
        runtime.events().onPlayerPermissionGroupChange(event);
    }

    @EventMethod
    public void onPlayerChangeGameMode(PlayerChangeGameModeEvent event) {
        runtime.events().onPlayerChangeGameMode(event);
    }
}
