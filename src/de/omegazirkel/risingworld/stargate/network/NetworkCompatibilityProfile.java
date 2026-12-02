package de.omegazirkel.risingworld.stargate.network;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import de.omegazirkel.risingworld.tools.db.ReadOnlyWorldDatabase;
import net.risingworld.api.Server;
import net.risingworld.api.World;

/** Approved V2 gameplay inputs. The relay validates the same schema and derives the routing key. */
public final class NetworkCompatibilityProfile {
    public static final List<String> FIELDS = List.of("gameMode", "restrictGameModeChange",
            "blueprintsRequireResources", "oreAvailability", "craftingProgression");

    public record Assessment(Map<String, Object> values, Map<String, String> unknown) {
        public Assessment {
            values = Map.copyOf(values);
            unknown = Map.copyOf(unknown);
        }

        public String code() {
            if (!unknown.isEmpty()) return null;
            String canonical = "oz-stargate-compat/v2\n" + String.join("\n",
                    FIELDS.stream().map(field -> values.get(field).toString()).toList());
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
                return "v2:" + HexFormat.of().formatHex(digest, 0, 16);
            } catch (NoSuchAlgorithmException ex) {
                throw new IllegalStateException("SHA-256 unavailable", ex);
            }
        }

        public Map<String, Object> wireProfile() {
            if (!unknown.isEmpty()) throw new IllegalStateException("Incomplete V2 compatibility profile");
            Map<String, Object> profile = new HashMap<>(values);
            profile.put("version", 2);
            return profile;
        }
    }

    private NetworkCompatibilityProfile() { }

    public static Assessment current(boolean restrictGameModeChange) {
        boolean loaded = World.isInitialized();
        return assess(Server::getOption, loaded ? persistedWorldMode() : null,
                loaded ? World.getOreAmount() : null, restrictGameModeChange);
    }

    private static String persistedWorldMode() {
        var folder = World.getWorldFolder();
        if (folder == null) return null;
        // The game has no global world-mode getter. Read only the saved mode, never the player database.
        try (var db = ReadOnlyWorldDatabase.open(folder.toPath().resolve("Meta.db").toString());
                var statement = db.prepareStatement("SELECT value FROM worldinfos WHERE key='gamemode'");
                var rows = statement.executeQuery()) {
            return rows.next() ? rows.getString(1) : null;
        } catch (SQLException ex) {
            return null;
        }
    }

    static Assessment assess(Function<String, String> option, String worldMode, Integer ore,
            boolean restrictGameModeChange) {
        Map<String, Object> values = new HashMap<>();
        Map<String, String> unknown = new HashMap<>();
        values.put("restrictGameModeChange", restrictGameModeChange);
        // The configured World_GameMode is creation-only. Require the saved and server modes
        // to agree while precedence for a connected player in a mixed-mode world is unverified.
        String gameMode = option.apply("Settings_GameMode");
        String serverMode = switch (gameMode == null ? "" : gameMode.strip()) {
            case "0" -> "survival";
            case "1" -> "creative";
            default -> null;
        };
        String savedMode = worldMode == null ? "" : worldMode.strip().toLowerCase(Locale.ROOT);
        if (serverMode == null) unknown.put("gameMode", gameMode == null ? "missing_value" : "invalid_value");
        else if (ore == null) unknown.put("gameMode", "world_uninitialized");
        else if (worldMode == null) unknown.put("gameMode", "world_mode_unavailable");
        else if (!savedMode.equals("survival") && !savedMode.equals("creative")) unknown.put("gameMode", "invalid_value");
        else if (!savedMode.equals(serverMode)) unknown.put("gameMode", "contradictory_game_mode");
        else values.put("gameMode", serverMode);
        if (ore == null) unknown.put("oreAvailability", "world_uninitialized");
        else switch (ore) {
            case 0 -> values.put("oreAvailability", "off");
            case 2 -> values.put("oreAvailability", "low");
            case 3 -> values.put("oreAvailability", "default");
            case 4 -> values.put("oreAvailability", "high");
            case 5 -> values.put("oreAvailability", "very_high");
            default -> unknown.put("oreAvailability", "invalid_value");
        }
        flag(option.apply("Settings_BlueprintsRequireResources"), "blueprintsRequireResources", values, unknown);
        flag(option.apply("Settings_CraftingProgression"), "craftingProgression", values, unknown);
        return new Assessment(values, unknown);
    }

    private static void flag(String option, String field, Map<String, Object> values, Map<String, String> unknown) {
        switch (option == null ? "" : option.strip().toLowerCase(Locale.ROOT)) {
            case "true" -> values.put(field, true);
            case "false" -> values.put(field, false);
            default -> unknown.put(field, option == null ? "missing_value" : "invalid_value");
        }
    }
}
