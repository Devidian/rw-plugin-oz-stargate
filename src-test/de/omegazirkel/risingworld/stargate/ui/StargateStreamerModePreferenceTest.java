package de.omegazirkel.risingworld.stargate.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.sql.DriverManager;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import de.omegazirkel.risingworld.tools.PlayerSettings;

public class StargateStreamerModePreferenceTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void defaultsToOffAndPersistsByPlayer() throws Exception {
        String url = "jdbc:sqlite:" + folder.newFile("player-settings.db").getAbsolutePath();
        try (var connection = DriverManager.getConnection(url)) {
            var settings = new PlayerSettings(connection);
            settings.setBoolean(2, "oz.stargate.travelScreenDisabled", true);
            assertFalse(StargatePlayerPluginSettings.storedStreamerMode(settings, 1));
            assertFalse(StargatePlayerPluginSettings.storedStreamerMode(settings, 2));
            StargatePlayerPluginSettings.setStoredStreamerMode(settings, 1, true);
            assertTrue(StargatePlayerPluginSettings.storedStreamerMode(settings, 1));
            assertFalse(StargatePlayerPluginSettings.storedStreamerMode(settings, 2));
        }
        try (var connection = DriverManager.getConnection(url)) {
            var settings = new PlayerSettings(connection);
            assertTrue(StargatePlayerPluginSettings.storedStreamerMode(settings, 1));
            assertFalse(StargatePlayerPluginSettings.storedStreamerMode(settings, 2));
            StargatePlayerPluginSettings.setStoredStreamerMode(settings, 1, false);
        }
        try (var connection = DriverManager.getConnection(url)) {
            assertFalse(StargatePlayerPluginSettings.storedStreamerMode(new PlayerSettings(connection), 1));
        }
    }
}
