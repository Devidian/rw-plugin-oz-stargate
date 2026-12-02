package de.omegazirkel.risingworld.stargate.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class NetworkCompatibilityProfileTest {
    private static final Map<String, String> DEFAULTS = Map.of(
            "Settings_GameMode", "0", "Settings_BlueprintsRequireResources", "True",
            "Settings_CraftingProgression", "True");

    @Test public void agreesWithRelayTestVectorAndIgnoresCreationOptionsAndSmelting() {
        String expected = "v2:b1708d59912005de15d6229c28245a85";
        assertEquals(expected, NetworkCompatibilityProfile.assess(DEFAULTS::get, "Survival", 3, true).code());
        var equivalent = Map.of("Settings_GameMode", " 0 ", "Settings_BlueprintsRequireResources", " TRUE ",
                "Settings_CraftingProgression", "true", "World_GameMode", "Creative",
                "World_OreAmount", "Off", "Settings_OreSmeltingDurationFactor", "2");
        assertEquals(expected, NetworkCompatibilityProfile.assess(equivalent::get, "Survival", 3, true).code());
    }

    @Test public void gameplayDifferencesSeparateNetworks() {
        String baseline = NetworkCompatibilityProfile.assess(DEFAULTS::get, "Survival", 3, true).code();
        assertNotEquals(baseline, NetworkCompatibilityProfile.assess(DEFAULTS::get, "Survival", 5, true).code());
        assertNotEquals(baseline, NetworkCompatibilityProfile.assess(DEFAULTS::get, "Survival", 3, false).code());
        for (String key : DEFAULTS.keySet()) {
            var changed = new HashMap<>(DEFAULTS);
            boolean creative = key.equals("Settings_GameMode");
            changed.put(key, creative ? "1" : "false");
            assertNotEquals(baseline, NetworkCompatibilityProfile.assess(changed::get,
                    creative ? "Creative" : "Survival", 3, true).code());
        }
    }

    @Test public void unsupportedOrUnavailableInputsNeverYieldACode() {
        var mixed = NetworkCompatibilityProfile.assess(Map.of(
                "Settings_GameMode", "2", "Settings_BlueprintsRequireResources", "maybe")::get, "Survival", 1, true);
        assertNull(mixed.code());
        assertEquals(Map.of("gameMode", "invalid_value", "oreAvailability", "invalid_value",
                "blueprintsRequireResources", "invalid_value", "craftingProgression", "missing_value"), mixed.unknown());
        assertNull(NetworkCompatibilityProfile.assess(DEFAULTS::get, null, null, true).code());
        var contradictory = NetworkCompatibilityProfile.assess(DEFAULTS::get, "Creative", 3, true);
        assertNull(contradictory.code());
        assertEquals("contradictory_game_mode", contradictory.unknown().get("gameMode"));
    }
}
