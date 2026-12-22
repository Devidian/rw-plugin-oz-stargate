package de.omegazirkel.risingworld.stargate.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.tools.ui.OZUIElement;
import net.risingworld.api.assets.TextureAsset;
import net.risingworld.api.assets.VideoAsset;
import net.risingworld.api.ui.UIElement;
import net.risingworld.api.ui.UIVideo;
import net.risingworld.api.events.player.ui.PlayerUIVideoEvent;
import net.risingworld.api.objects.Player;
import net.risingworld.api.ui.UITarget;
import net.risingworld.api.ui.style.Pivot;
import net.risingworld.api.ui.style.ScaleMode;

/** Owns one travel visualization per player across the HUD and native loading screen. */
public final class TravelScreenService {
    public static final long DURATION_MS = 10_000L;
    private final OZStargate plugin;
    private final TextureAsset image;
    private final Supplier<String> videoUrl;
    private static final class Display {
        final Player player;
        final UITarget target;
        final long startedAt;
        final TravelScreenMode mode;
        final OZUIElement screen;
        UIVideo video;
        VideoAsset asset;
        Display(Player player, UITarget target, long startedAt, TravelScreenMode mode, OZUIElement screen) {
            this.player = player;
            this.target = target;
            this.startedAt = startedAt;
            this.mode = mode;
            this.screen = screen;
        }
    }
    private final Map<String, Display> active = new HashMap<>();
    private record Pending(Player player, Runnable completion) { }
    private final Map<String, Pending> arrivals = new HashMap<>();

    public TravelScreenService(OZStargate plugin, Supplier<String> videoUrl) {
        this.plugin = plugin;
        this.videoUrl = videoUrl;
        image = loadImage(Path.of(plugin.getPath(), "assets", "ui", "travel-tunnel.png"));
    }

    private static TextureAsset loadImage(Path path) {
        try {
            TextureAsset asset = Files.isRegularFile(path) ? TextureAsset.loadFromFile(path.toString()) : null;
            if (asset != null) return asset;
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("Cannot load Stargate travel image: " + ex.getMessage());
            return null;
        }
        OZStargate.logger().warn("Cannot load Stargate travel image: " + path);
        return null;
    }

    public void show(Player player, long startedAt, TravelScreenMode mode) {
        if (player == null || !player.isConnected()) return;
        show(player, startedAt, mode, UITarget.HUD);
    }

    /** The connection lifecycle owns the loading screen's lifetime. */
    public void showLoading(Player player, TravelScreenMode mode) {
        if (player == null) return;
        show(player, 0, mode, UITarget.LoadingScreen);
    }

    private void show(Player player, long startedAt, TravelScreenMode mode, UITarget target) {
        String uid = player.getUID();
        Display existing = active.get(uid);
        if (existing != null && existing.player == player && existing.target == target && existing.startedAt == startedAt
                && existing.mode == mode) return;
        remove(uid);
        boolean loading = target == UITarget.LoadingScreen;
        long remaining = remainingMs(startedAt, System.currentTimeMillis());
        if (!canDisplay(target, mode, remaining)) return;

        try {
            OZUIElement screen = new OZUIElement();
            configureFullscreen(screen);
            if (!loading) {
                screen.setBackgroundColor(0f, 0f, 0f, 1f);
            }
            Display display = new Display(player, target, startedAt, mode, screen);
            String url = mode == TravelScreenMode.VIDEO ? configuredVideoUrl() : "";
            if (url.isBlank() && image == null) return;
            if (url.isBlank() || loading) showStillImage(display);
            active.put(uid, display);
            player.addUIElement(screen, target);
            if (!url.isBlank()) {
                playVideo(display, url, loading ? 0f : (DURATION_MS - remaining) / 1000f);
                if (display.video == null && !loading) showStillImage(display);
                if (display.video == null && image == null) remove(uid);
            }
            if (!loading) plugin.executeDelayed(remaining / 1000f, () -> {
                if (active.get(uid) == display && !arrivals.containsKey(uid)) remove(uid);
            });
        } catch (RuntimeException ex) {
            remove(uid);
            OZStargate.logger().warn("Cannot display Stargate travel media: " + videoErrorMessage(ex.getMessage()));
        }
    }

    static boolean canDisplay(UITarget target, TravelScreenMode mode, long remaining) {
        return mode.visible() && (target == UITarget.LoadingScreen || remaining > 0);
    }

    private String configuredVideoUrl() {
        try {
            return Objects.requireNonNullElse(videoUrl.get(), "");
        } catch (RuntimeException ex) {
            OZStargate.logger().warn(videoErrorMessage(ex.getMessage()));
            return "";
        }
    }

    private void playVideo(Display display, String url, float offset) {
        try {
            display.asset = VideoAsset.loadFromURL(url);
            if (display.asset == null) return;
            display.video = new UIVideo(display.asset);
            configureFullscreen(display.video);
            display.screen.addChild(display.video);
            display.video.play(offset);
        } catch (RuntimeException ex) {
            clearVideo(display);
            OZStargate.logger().warn(videoErrorMessage(ex.getMessage()));
        }
    }

    public void videoEvent(PlayerUIVideoEvent event) {
        String uid = event.getPlayer().getUID();
        Display display = active.get(uid);
        if (display == null || display.video == null || display.video != event.getUIElement()) return;
        boolean failed = event.getEventType() == PlayerUIVideoEvent.Type.Error;
        if (failed || (display.target == UITarget.LoadingScreen && image != null
                && event.getEventType() == PlayerUIVideoEvent.Type.Ended)) {
            if (failed) OZStargate.logger().warn(videoErrorMessage(event.getErrorMessage()));
            clearVideo(display);
            if (image == null) {
                remove(uid);
            } else if (display.target == UITarget.HUD) {
                try {
                    showStillImage(display);
                } catch (RuntimeException ex) {
                    remove(uid);
                    OZStargate.logger().warn("Cannot display Stargate travel image: " + ex.getMessage());
                }
            }
        }
    }

    private void showStillImage(Display display) {
        if (image == null) return;
        OZUIElement still = new OZUIElement();
        configureFullscreen(still);
        still.style.backgroundImage.set(image);
        still.style.backgroundImageScaleMode.set(display.target == UITarget.LoadingScreen
                ? ScaleMode.ScaleAndCrop : ScaleMode.StretchToFill);
        display.screen.addChild(still);
    }

    private static void configureFullscreen(UIElement element) {
        element.setPivot(Pivot.UpperLeft);
        element.setPosition(0, 0, true);
        element.setSize(100, 100, true);
        element.setClickable(false);
        element.setPickable(false);
    }

    static String videoErrorMessage(String error) {
        if (error == null || error.isBlank()) return "Stargate travel video playback failed";
        return "Stargate travel video playback failed: " + error.replaceAll("https?://\\S+", "[video URL]");
    }

    private void clearVideo(Display display) {
        UIVideo video = display.video;
        VideoAsset asset = display.asset;
        display.video = null;
        display.asset = null;
        try {
            if (video != null) video.stop();
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("Cannot stop Stargate travel video: " + ex.getMessage());
        }
        try {
            if (video != null) display.screen.removeChild(video);
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("Cannot remove Stargate travel video: " + ex.getMessage());
        }
        try {
            if (asset != null) {
                asset.dispose();
            }
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("Cannot dispose of Stargate travel video: " + ex.getMessage());
        }
    }

    public static long remainingMs(long startedAt, long now) {
        if (startedAt <= 0 || startedAt > now + 1_000L) return 0;
        return Math.max(0, DURATION_MS - Math.max(0, now - startedAt));
    }

    /** Complete a positioned arrival only after the source-server travel deadline. */
    public void finishArrival(Player player, long startedAt, Runnable completion) {
        Objects.requireNonNull(completion);
        String uid = player.getUID();
        Pending pending = new Pending(player, completion);
        arrivals.put(uid, pending);
        long remaining = remainingMs(startedAt, System.currentTimeMillis());
        if (remaining == 0) { complete(player); return; }
        plugin.executeDelayed(remaining / 1000f, () -> {
            if (arrivals.get(uid) == pending) {
                if (player.isConnected()) complete(player);
                else cancelArrival(player);
            }
        });
    }

    /** Run only while this arrival still owns the screen and the player is connected. */
    public void duringArrival(Player player, float delay, Runnable action) {
        String uid = player.getUID();
        Pending pending = arrivals.get(uid);
        if (pending == null) return;
        plugin.executeDelayed(delay, () -> {
            if (arrivals.get(uid) == pending && player.isConnected()) action.run();
        });
    }

    /** Disconnect cancels the live callback; persisted arrivals resume after reconnect. */
    public void disconnect(Player player) {
        cancelArrival(player);
    }

    /** Drop a pending completion when its owner has recovered by another path. */
    public void cancelArrival(Player player) {
        if (player == null) return;
        arrivals.remove(player.getUID());
        remove(player);
    }

    private void complete(Player player) {
        String uid = player.getUID();
        Pending pending = arrivals.remove(uid);
        Display display = active.get(uid);
        try {
            if (pending != null) pending.completion().run();
        } finally {
            if (active.get(uid) == display) remove(uid);
        }
    }

    public void removeLoading(Player player) {
        if (player == null) return;
        String uid = player.getUID();
        Display display = active.get(uid);
        if (display != null && display.target == UITarget.LoadingScreen) remove(uid);
    }

    public void remove(Player player) {
        if (player != null) remove(player.getUID());
    }

    private void remove(String uid) {
        Display display = active.remove(uid);
        if (display == null) return;
        clearVideo(display);
        try {
            if (display.player.isConnected()) display.player.removeUIElement(display.screen);
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("Cannot remove Stargate travel screen: " + ex.getMessage());
        }
    }

    public void close() {
        try {
            for (Pending pending : List.copyOf(arrivals.values())) complete(pending.player());
        } finally {
            for (String uid : List.copyOf(active.keySet())) remove(uid);
            if (image != null) image.dispose();
        }
    }
}
