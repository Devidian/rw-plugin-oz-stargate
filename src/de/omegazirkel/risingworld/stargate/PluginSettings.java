package de.omegazirkel.risingworld.stargate;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ArrayList;
import de.omegazirkel.risingworld.stargate.audio.AudioThemeCatalog;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.tools.OZLogger;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.settings.AdminSettingsEntry;
import de.omegazirkel.risingworld.tools.settings.AdminSettingsType;
import de.omegazirkel.risingworld.tools.settings.JsonSettingsFile;
import de.omegazirkel.risingworld.tools.settings.SettingsFileEditor;
import net.risingworld.api.World;

public class PluginSettings {
	private static final String SPAWN_AT_STARGATES = "arrival.spawnAtStargates";
	private static PluginSettings instance = null;
	public final de.omegazirkel.risingworld.tools.settings.EventLogSettings eventLogs =
			new de.omegazirkel.risingworld.tools.settings.EventLogSettings(
					"internal", "external_departure", "external_arrival", "discovery",
					"network_connected", "network_disconnected", "network_code_changed");

	private static OZStargate plugin;

	private static OZLogger logger() {
		return OZStargate.logger();
	}

	// Settings
	public boolean enableWelcomeMessage = false;
	public String relayUrl = "wss://rw-sgn.omega-zirkel.de/ws";
	public String relayAdvertisedHost = "";
	public String serverPassword = "";
	public String networkCodeOverride = "";
	public boolean automaticNetworkV2 = false;
	public String networkCodeTrusted = "";
	public boolean networkEnabled = false;
	public boolean forbidChangeGameMode = true;
	public String audioTheme = "silent";
	public String travelVideoUrl = "";
	public volatile boolean travelBundledVideoEnabled = true;
	public String travelVideoPublicBaseUrl = "";
	public int audioVolume = 70;
	public int discoverySuccessPercent = 75;
	public int discoveryRadiusSectors = 10;
	public int discoveryCooldownMinutes = 5;
	public boolean discoveryNoAdminCooldown = false;
	public volatile boolean spawnNewPlayersAtStargates = true;
	public boolean randomFirstArrival = true;
	private Path audioDirectory;
	private Path settingsFile;
	private java.util.Map<String, String> currentSettings = new LinkedHashMap<>();
	private java.util.Map<String, String> defaultSettings = new LinkedHashMap<>();

	// END Settings

	public static PluginSettings getInstance(OZStargate p) {
		plugin = p;
		return getInstance();
	}

	public static PluginSettings getInstance() {

		if (instance == null) {
			instance = new PluginSettings();
		}
		return instance;
	}

	private PluginSettings() {
	}

	public void initSettings() {
		Path pluginPath = Path.of(plugin.getPath() != null ? plugin.getPath() : ".");
		audioDirectory = pluginPath.resolve("audio");
		initSettings(pluginPath.resolve("settings." + safeWorldName() + ".json").toString());
	}

	public Path worldSettingsPath() {
		return settingsFile;
	}

	public void initSettings(String filePath) {
		settingsFile = Path.of(filePath);
		Path defaultSettingsFile = settingsFile.resolveSibling("settings.default.json");
		try {
			JsonSettingsFile.prepareWorldSettings(settingsFile);
			java.util.Map<String, String> settings = JsonSettingsFile.loadFlat(settingsFile);
			java.util.Map<String, String> defaults = JsonSettingsFile.loadFlat(defaultSettingsFile);
			eventLogs.load(settings::get);

			// motd settings
			enableWelcomeMessage = settings.getOrDefault("enableWelcomeMessage",
					defaults.getOrDefault("enableWelcomeMessage", "false")).contentEquals("true");

			relayUrl = settings.getOrDefault("relay.url", defaults.getOrDefault("relay.url", relayUrl));
			relayAdvertisedHost = settings.getOrDefault("relay.advertisedHost", "").trim();
			serverPassword = settings.getOrDefault("travel.serverPassword", "");
			networkCodeOverride = settings.getOrDefault("networkCode.override", "").trim();
			automaticNetworkV2 = Boolean.parseBoolean(settings.getOrDefault("networkCode.automaticV2",
					defaults.getOrDefault("networkCode.automaticV2", "false")));
			networkCodeTrusted = settings.getOrDefault("networkCode.trusted", "").trim();
			networkEnabled = Boolean.parseBoolean(settings.getOrDefault("network.enabled",
					defaults.getOrDefault("network.enabled", "false")));
			forbidChangeGameMode = Boolean.parseBoolean(settings.getOrDefault("forbiddenActions.ChangeGameMode",
					defaults.getOrDefault("forbiddenActions.ChangeGameMode", "true")));
			travelVideoUrl = settings.getOrDefault("travel.videoUrl", defaults.getOrDefault("travel.videoUrl", "")).trim();
			travelBundledVideoEnabled = Boolean.parseBoolean(settings.getOrDefault("travel.bundledVideoEnabled",
					defaults.getOrDefault("travel.bundledVideoEnabled", "true")));
			travelVideoPublicBaseUrl = settings.getOrDefault("travel.videoPublicBaseUrl",
					defaults.getOrDefault("travel.videoPublicBaseUrl", "")).trim();
			String selectedTheme = settings.getOrDefault("audio.theme", defaults.getOrDefault("audio.theme", "silent"));
			audioTheme = availableAudioThemes().contains(selectedTheme) ? selectedTheme : "silent";
			try { audioVolume = Math.max(0, Math.min(100, Integer.parseInt(settings.getOrDefault("audio.volume",
					defaults.getOrDefault("audio.volume", "70"))))); }
			catch (NumberFormatException invalid) { audioVolume = 70; }
			discoverySuccessPercent = boundedInt(settings, defaults, "discovery.successPercent", 75, 0, 100);
			discoveryRadiusSectors = boundedInt(settings, defaults, "discovery.radiusSectors", 10, 2, 50);
			discoveryCooldownMinutes = boundedInt(settings, defaults, "discovery.cooldownMinutes", 5, 0, 1440);
			discoveryNoAdminCooldown = Boolean.parseBoolean(settings.getOrDefault("discovery.noAdminCooldown",
					defaults.getOrDefault("discovery.noAdminCooldown", "false")));
			spawnNewPlayersAtStargates = Boolean.parseBoolean(settings.getOrDefault(SPAWN_AT_STARGATES,
					defaults.getOrDefault(SPAWN_AT_STARGATES, "true")));
			randomFirstArrival = Boolean.parseBoolean(settings.getOrDefault("arrival.randomGate",
					defaults.getOrDefault("arrival.randomGate", "true")));
			logger().info(plugin.getName() + " Plugin settings loaded");
			logger().info("Sending welcome message on login is: " + String.valueOf(enableWelcomeMessage));
			currentSettings = settings;
			defaultSettings = defaults;

		} catch (com.google.gson.JsonParseException ex) {
			throw new IllegalStateException("Invalid Stargate settings JSON");
		} catch (IOException ex) {
			logger().error("IOException on initSettings: " + ex.getMessage());
			ex.printStackTrace();
		} catch (NumberFormatException ex) {
			logger().error("NumberFormatException on initSettings: " + ex.getMessage());
			ex.printStackTrace();
		}
	}

	public List<AdminSettingsEntry> adminSettingsEntries() {
		I18n i18n = I18n.getInstance(plugin.getDescription("name"));
		List<AdminSettingsEntry> entries = new ArrayList<>(Arrays.asList(
				AdminSettingsEntry.group("playerMessages", i18n.get("tc.setting.playermessages.label"),
						i18n.get("tc.setting.playermessages.desc")),
				entry("enableWelcomeMessage", i18n.get("tc.setting.enablewelcomemessage.label"),
						i18n.get("tc.setting.enablewelcomemessage.desc"),
						AdminSettingsType.BOOLEAN),
				AdminSettingsEntry.group("network", i18n.get("tc.stargate.network.settings.title"),
						i18n.get("tc.stargate.network.settings.desc")),
				entry("network.enabled", i18n.get("tc.stargate.network.settings.enabled"),
						i18n.get("tc.stargate.network.settings.enabled_desc"), AdminSettingsType.BOOLEAN),
				entry("relay.url", i18n.get("tc.stargate.network.settings.url"),
						i18n.get("tc.stargate.network.settings.url_desc"), AdminSettingsType.STRING),
				entry("relay.advertisedHost", i18n.get("tc.stargate.network.settings.host"),
						i18n.get("tc.stargate.network.settings.host_desc"), AdminSettingsType.STRING),
				entry("networkCode.override", i18n.get("tc.stargate.network.settings.override"),
						i18n.get("tc.stargate.network.settings.override_desc"), AdminSettingsType.STRING),
				entry("networkCode.automaticV2", i18n.get("tc.stargate.network.settings.automatic_v2"),
						i18n.get("tc.stargate.network.settings.automatic_v2_desc"), AdminSettingsType.BOOLEAN),
				AdminSettingsEntry.group("forbiddenActions", i18n.get("tc.stargate.trust.settings.title"),
						i18n.get("tc.stargate.trust.settings.desc")),
				entry("forbiddenActions.ChangeGameMode", i18n.get("tc.stargate.trust.settings.change_mode"),
						i18n.get("tc.stargate.trust.settings.change_mode_desc"), AdminSettingsType.BOOLEAN)));
		entries.add(AdminSettingsEntry.group("travel", i18n.get("tc.setting.travel.label"),
				i18n.get("tc.setting.travel.desc")));
		entries.add(entry("travel.videoUrl", i18n.get("tc.setting.travel.videourl.label"),
				i18n.get("tc.setting.travel.videourl.desc"), AdminSettingsType.STRING));
		entries.add(entry("travel.bundledVideoEnabled", i18n.get("tc.setting.travel.bundledvideoenabled.label"),
				i18n.get("tc.setting.travel.bundledvideoenabled.desc"), AdminSettingsType.BOOLEAN));
		entries.add(entry("travel.videoPublicBaseUrl", i18n.get("tc.setting.travel.videopublicbaseurl.label"),
				i18n.get("tc.setting.travel.videopublicbaseurl.desc"), AdminSettingsType.STRING));
		entries.add(AdminSettingsEntry.group("audio", i18n.get("tc.stargate.audio.settings.title"),
				i18n.get("tc.stargate.audio.settings.desc")));
		entries.add(new AdminSettingsEntry("audio.theme", i18n.get("tc.stargate.audio.settings.theme"),
				i18n.get("tc.stargate.audio.settings.theme_desc"), audioTheme, "silent", AdminSettingsType.SELECT,
				false, value -> availableAudioThemes().contains(value)
					&& SettingsFileEditor.writeValue(settingsFile, "audio.theme", value),
				availableAudioThemes()));
		entries.add(new AdminSettingsEntry("audio.volume", i18n.get("tc.stargate.audio.settings.volume"),
				i18n.get("tc.stargate.audio.settings.volume_desc"), Integer.toString(audioVolume), "70",
				AdminSettingsType.INTEGER, false, value -> {
					try {
						int parsed = Integer.parseInt(value);
						return parsed >= 0 && parsed <= 100
								&& SettingsFileEditor.writeValue(settingsFile, "audio.volume", Integer.toString(parsed));
					} catch (NumberFormatException invalid) { return false; }
				}));
		entries.add(AdminSettingsEntry.group("discovery", i18n.get("tc.stargate.discovery.settings.title"),
				i18n.get("tc.stargate.discovery.settings.desc")));
		entries.add(discoveryEntry("discovery.successPercent", i18n.get("tc.stargate.discovery.settings.success"),
				i18n.get("tc.stargate.discovery.settings.success_desc"), 75, 0, 100));
		entries.add(discoveryEntry("discovery.radiusSectors", i18n.get("tc.stargate.discovery.settings.radius"),
				i18n.get("tc.stargate.discovery.settings.radius_desc"), 10, 2, 50));
		entries.add(discoveryEntry("discovery.cooldownMinutes", i18n.get("tc.stargate.discovery.settings.cooldown"),
				i18n.get("tc.stargate.discovery.settings.cooldown_desc"), 5, 0, 1440));
		entries.add(entry("discovery.noAdminCooldown", i18n.get("tc.stargate.discovery.settings.no_admin_cooldown"),
				i18n.get("tc.stargate.discovery.settings.no_admin_cooldown_desc"), AdminSettingsType.BOOLEAN));
		entries.add(AdminSettingsEntry.group("arrival", i18n.get("tc.stargate.arrival.settings.title"),
				i18n.get("tc.stargate.arrival.settings.desc")));
		entries.add(new AdminSettingsEntry(SPAWN_AT_STARGATES, i18n.get("tc.setting.arrival.spawnatstargates.label"),
				i18n.get("tc.setting.arrival.spawnatstargates.desc"), Boolean.toString(spawnNewPlayersAtStargates),
				defaultSettings.getOrDefault(SPAWN_AT_STARGATES, "true"), AdminSettingsType.BOOLEAN,
				false, value -> SettingsFileEditor.writeValue(settingsFile, SPAWN_AT_STARGATES, value)));
		entries.add(entry("arrival.randomGate", i18n.get("tc.stargate.arrival.settings.random"),
				i18n.get("tc.stargate.arrival.settings.random_desc"), AdminSettingsType.BOOLEAN));
		entries.addAll(eventLogs.entries(settingsFile));
		return entries;
	}

	private AdminSettingsEntry discoveryEntry(String key, String label, String description, int fallback, int min, int max) {
		return new AdminSettingsEntry(key, label, description,
				currentSettings.getOrDefault(key, defaultSettings.getOrDefault(key, Integer.toString(fallback))),
				Integer.toString(fallback), AdminSettingsType.INTEGER, false, value -> {
					try {
						int parsed = Integer.parseInt(value);
						return parsed >= min && parsed <= max && SettingsFileEditor.writeValue(settingsFile, key, value);
					} catch (NumberFormatException invalid) { return false; }
				});
	}

	private static int boundedInt(java.util.Map<String, String> settings, java.util.Map<String, String> defaults,
			String key, int fallback, int min, int max) {
		try {
			int parsed = Integer.parseInt(settings.getOrDefault(key, defaults.getOrDefault(key, Integer.toString(fallback))));
			return parsed >= min && parsed <= max ? parsed : fallback;
		} catch (NumberFormatException invalid) { return fallback; }
	}

	public Path audioDirectory() { return audioDirectory; }

	public List<String> availableAudioThemes() {
		return AudioThemeCatalog.list(audioDirectory);
	}

	public synchronized void trustNetworkCode(String code) {
		if (code == null || code.isBlank() || settingsFile == null || code.equals(networkCodeTrusted)) return;
		if (SettingsFileEditor.writeValue(settingsFile, "networkCode.trusted", code)) {
			networkCodeTrusted = code;
			currentSettings.put("networkCode.trusted", code);
		}
	}

	public synchronized void setDetectedHost(String host) {
		if (host == null || host.isBlank() || !relayAdvertisedHost.isBlank() || settingsFile == null) return;
		if (SettingsFileEditor.writeValue(settingsFile, "relay.advertisedHost", host)) {
			relayAdvertisedHost = host;
			currentSettings.put("relay.advertisedHost", host);
		} else logger().warn("Could not save automatically detected Stargate host");
	}

	private AdminSettingsEntry entry(String key, String label, String description, AdminSettingsType type) {
		return new AdminSettingsEntry(
				key,
				label,
				description,
				currentSettings.getOrDefault(key, defaultSettings.getOrDefault(key, "")),
				defaultSettings.getOrDefault(key, ""),
				type,
				false,
				value -> SettingsFileEditor.writeValue(settingsFile, key, value));
	}

	private static String safeWorldName() {
		String world;
		try {
			world = World.getName();
		} catch (LinkageError ex) {
			world = "default";
		}
		return (world == null || world.isBlank() ? "default" : world).replaceAll("[^A-Za-z0-9._-]", "_");
	}
}
