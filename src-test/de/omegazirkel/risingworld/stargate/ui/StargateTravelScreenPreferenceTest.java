package de.omegazirkel.risingworld.stargate.ui;

import static org.junit.Assert.assertEquals;

import java.sql.DriverManager;

import org.junit.Test;

import de.omegazirkel.risingworld.tools.PlayerSettings;

public class StargateTravelScreenPreferenceTest {
    @Test
    public void preservesLegacySettingsAndUsesAnExplicitNewChoice() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            PlayerSettings settings = new PlayerSettings(connection);
            int player = 1;

            assertEquals(TravelScreenMode.VIDEO, StargatePlayerPluginSettings.storedTravelScreenMode(settings, player));
            settings.setBoolean(player, "oz.stargate.travelScreenDisabled", true);
            assertEquals(TravelScreenMode.OFF, StargatePlayerPluginSettings.storedTravelScreenMode(settings, player));

            for (TravelScreenMode mode : TravelScreenMode.values()) {
                settings.setString(player, "oz.stargate.travelScreenMode", mode.name());
                assertEquals(mode, StargatePlayerPluginSettings.storedTravelScreenMode(settings, player));
            }
        }
    }
}
