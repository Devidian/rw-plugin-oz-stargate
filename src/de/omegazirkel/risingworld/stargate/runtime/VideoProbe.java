package de.omegazirkel.risingworld.stargate.runtime;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.stargate.ui.StargateChat;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.risingworld.api.assets.VideoAsset;
import net.risingworld.api.events.player.ui.PlayerUIVideoEvent;
import net.risingworld.api.objects.Player;
import net.risingworld.api.ui.UITarget;
import net.risingworld.api.ui.UIVideo;

/** Administrator diagnostic for the standalone game video API. */
final class VideoProbe {
    private static final String URL = "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.webm";
    private final Map<String, Probe> active = new HashMap<>();

    private record Probe(Player player, UIVideo video, VideoAsset asset) {}

    void start(OZStargate plugin, Player player, String requestedUrl) {
        String url = requestedUrl == null ? URL : requestedUrl;
        if (!isVideoUrl(url)) {
            usage(player);
            return;
        }
        stop(player);
        VideoAsset asset;
        try {
            asset = VideoAsset.loadFromURL(url);
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("UI video probe: API could not register the video URL");
            return;
        }
        if (asset == null) {
            OZStargate.logger().warn("UI video probe: API could not register the reference URL");
            return;
        }
        UIVideo video = new UIVideo(asset);
        video.setPosition(20, 20, true);
        video.setSize(60, 60, true);
        video.setClickable(false);
        video.setPickable(false);
        Probe probe = new Probe(player, video, asset);
        String uid = player.getUID();
        active.put(uid, probe);
        try {
            plugin.executeDelayed(12, () -> {
                if (active.get(uid) == probe) {
                    OZStargate.logger().info("UI video probe: timeout");
                    stop(player);
                }
            });
            player.addUIElement(video, UITarget.HUD);
            OZStargate.logger().info("UI video probe: requesting playback");
            video.play();
        } catch (RuntimeException ex) {
            stop(player);
            OZStargate.logger().warn("UI video probe: could not start playback (" + ex.getClass().getSimpleName() + ")");
        }
    }

    void usage(Player player) {
        StargateChat.debug(player, "/" + StargatePluginRuntime.COMMAND + " testvideo [https://example.org/video.mp4]");
    }

    void event(PlayerUIVideoEvent event) {
        Player player = event.getPlayer();
        Probe probe = active.get(player.getUID());
        if (probe == null || probe.video() != event.getUIElement()) return;
        switch (event.getEventType()) {
            case Error -> {
                String error = event.getErrorMessage();
                OZStargate.logger().warn("UI video probe: Error" + (error == null ? ""
                        : ", " + error.replaceAll("(?i)https?://\\S+", "[video URL]")));
                stop(player);
            }
            case Ended -> {
                OZStargate.logger().info("UI video probe: Ended");
                stop(player);
            }
            default -> OZStargate.logger().info("UI video probe: " + event.getEventType());
        }
    }

    private static boolean isVideoUrl(String url) {
        try {
            URI uri = URI.create(url);
            return uri.getHost() != null && uri.getUserInfo() == null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    void stop(Player player) {
        Probe probe = active.remove(player.getUID());
        if (probe != null) release(probe);
    }

    void close() {
        List<Probe> probes = List.copyOf(active.values());
        active.clear();
        probes.forEach(this::release);
    }

    private void release(Probe probe) {
        try {
            probe.player().removeUIElement(probe.video());
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("UI video probe: could not remove HUD element");
        }
        try {
            probe.asset().dispose();
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("UI video probe: could not dispose of video asset");
        }
    }
}
