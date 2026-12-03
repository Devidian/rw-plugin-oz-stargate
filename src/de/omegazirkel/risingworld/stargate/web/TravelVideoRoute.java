package de.omegazirkel.risingworld.stargate.web;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.stargate.PluginSettings;
import net.risingworld.api.Server;
import net.risingworld.api.events.general.HttpRequestEvent;
import net.risingworld.api.events.general.HttpRequestEvent.HttpMethod;

/** Publishes the bundled travel clip through Rising World's dedicated-server webserver. */
public final class TravelVideoRoute {
    private static final String ROUTE = "media/wormhole-v1.mp4";

    private final OZStargate plugin;
    private final PluginSettings settings;
    private final Path file;
    private volatile String registeredPath;

    public TravelVideoRoute(OZStargate plugin, PluginSettings settings) {
        this.plugin = plugin;
        this.settings = settings;
        file = Path.of(plugin.getPath(), "assets", ROUTE).toAbsolutePath().normalize();
    }

    public void start() {
        if (registeredPath != null || Server.getType() != Server.Type.Dedicated
                || !enabledServerOption("Server_WebserverEnabled")
                || !enabledServerOption("Server_WebserverExposePlugins")) return;

        if (!Files.isRegularFile(file)) {
            OZStargate.logger().warn("Missing bundled Stargate travel video: " + file);
            return;
        }
        String path = plugin.getWebserverRoute(ROUTE);
        if (path != null) {
            plugin.registerWebserverHandler(ROUTE);
            registeredPath = path;
        }
    }

    public void close() {
        if (registeredPath != null) {
            registeredPath = null;
            plugin.unregisterWebserverHandler(ROUTE);
        }
    }

    public String videoUrl() {
        return resolveUrl(settings.travelVideoUrl, availablePath(), settings.travelVideoPublicBaseUrl);
    }

    public void onRequest(HttpRequestEvent event) {
        String path = registeredPath;
        if (path == null || !path.equals(event.getPath())) return;

        event.setResponseHeader("Cache-Control", "no-store");
        if (!settings.travelBundledVideoEnabled || !Files.isRegularFile(file)) {
            event.setResponseCode(404);
            return;
        }
        if (event.getMethod() != HttpMethod.GET && event.getMethod() != HttpMethod.HEAD) {
            event.setResponseCode(405);
            event.setResponseHeader("Allow", "GET, HEAD");
            return;
        }
        // This public route serves only the fixed media asset. Other OZ routes keep their own authorization.
        event.setResponseFile(file.toFile(), "video/mp4");
    }

    private String availablePath() {
        String path = registeredPath;
        return path != null && settings.travelBundledVideoEnabled && Files.isRegularFile(file) ? path : null;
    }

    private static boolean enabledServerOption(String key) {
        String value = Server.getOption(key);
        return value != null && "true".equalsIgnoreCase(value.trim());
    }

    static String resolveUrl(String override, String path, String publicBase) {
        if (!override.isBlank()) return httpUri(override) != null ? override : "";
        if (path == null) return "";
        // A root-relative VideoAsset URL uses the game client's existing server connection.
        if (publicBase.isBlank()) return path;

        URI base = httpUri(publicBase);
        if (base == null || base.getRawUserInfo() != null || base.getRawQuery() != null
                || base.getRawFragment() != null) return "";
        return base.toASCIIString().replaceFirst("/+$", "") + path;
    }

    private static URI httpUri(String value) {
        try {
            URI uri = URI.create(value);
            if (uri.getHost() != null && uri.getPort() != 0 && uri.getPort() <= 65535
                    && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
                return uri;
            }
        } catch (IllegalArgumentException ex) {
            // Invalid video configuration leaves the travel still image visible.
        }
        return null;
    }
}
