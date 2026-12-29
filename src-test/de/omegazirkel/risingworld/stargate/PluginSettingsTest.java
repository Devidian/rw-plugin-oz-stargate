package de.omegazirkel.risingworld.stargate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.settings.AdminSettingsType;

public class PluginSettingsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void initialStargateSpawnDefaultsOnAndRestoresPersistedChanges() throws Exception {
        var plugin = new OZStargate() {
            @Override public String getDescription(String key) { return "OZStargate settings test"; }
            @Override public String getPath() { return "src"; }
        };
        var translations = I18n.getInstance(plugin);
        var settings = PluginSettings.getInstance(plugin);
        var worldSettings = folder.newFile("settings.world.json").toPath();
        Files.writeString(worldSettings, "{}");

        settings.initSettings(worldSettings.toString());
        assertTrue(settings.spawnNewPlayersAtStargates);
        var spawnSetting = settings.adminSettingsEntries().stream()
                .filter(entry -> entry.getKey().equals("arrival.spawnAtStargates"))
                .findFirst().orElseThrow();
        String key = "tc.setting." + spawnSetting.getKey().toLowerCase(java.util.Locale.ROOT);
        assertEquals("Neue Spieler an Stargates spawnen", translations.get(key + ".label", "de"));
        assertTrue(translations.get(key + ".desc", "de").contains("Erstspawn"));
        assertEquals("Spawn new players at Stargates", translations.get(key + ".label", "en"));
        assertEquals(AdminSettingsType.BOOLEAN, spawnSetting.getType());
        assertEquals("true", spawnSetting.getValue());
        assertEquals("true", spawnSetting.getDefaultValue());

        assertTrue(spawnSetting.write("false"));
        settings.initSettings(worldSettings.toString());
        assertFalse(settings.spawnNewPlayersAtStargates);

        assertTrue(spawnSetting.write("true"));
        settings.initSettings(worldSettings.toString());
        assertTrue(settings.spawnNewPlayersAtStargates);
    }
}
