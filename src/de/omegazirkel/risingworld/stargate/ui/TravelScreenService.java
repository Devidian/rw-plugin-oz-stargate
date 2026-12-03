package de.omegazirkel.risingworld.stargate.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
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

/** A travel HUD with optional video and one deadline per local or destination-server display. */
public final class TravelScreenService {
    public static final long DURATION_MS = 10_000L;
    private final OZStargate plugin;
    private final TextureAsset image;
    private final Supplier<String> videoUrl;
    private static final class Display {
        final long startedAt;
        final TravelScreenMode mode;
        final OZUIElement screen;
        UIVideo video;
        VideoAsset asset;
        Display(long startedAt, TravelScreenMode mode, OZUIElement screen) {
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
        Path path = Path.of(plugin.getPath(), "assets", "ui", "travel-tunnel.png");
        if (!Files.isRegularFile(path)) throw new IllegalStateException("Missing travel image: " + path);
        image = TextureAsset.loadFromFile(path.toString());
        if (image == null) throw new IllegalStateException("Cannot load travel image: " + path);
    }

    public void show(Player player, long startedAt, TravelScreenMode mode) {
        if (player == null || !player.isConnected()) return;
        String uid = player.getUID();
        Display existing = active.get(uid);
        if (existing != null && existing.startedAt == startedAt && existing.mode == mode) return;
        remove(player);
        long remaining = remainingMs(startedAt, System.currentTimeMillis());
        if (!mode.visible() || remaining == 0 || image == null) return;
        OZUIElement screen = new OZUIElement();
        configureFullscreen(screen);
        screen.setBackgroundColor(0f, 0f, 0f, 1f);
        Display display = new Display(startedAt, mode, screen);
        String url = mode == TravelScreenMode.VIDEO ? videoUrl.get() : "";
        if (url.isBlank()) showStillImage(display);
        active.put(uid, display);
        player.addUIElement(screen, UITarget.HUD);
        if (!url.isBlank()) {
            try {
                display.asset = VideoAsset.loadFromURL(url);
                if (display.asset != null) {
                    display.video = new UIVideo(display.asset);
                    configureFullscreen(display.video);
                    screen.addChild(display.video);
                    display.video.play((DURATION_MS - remaining) / 1000f);
                }
            } catch (RuntimeException ex) {
                clearVideo(display);
                OZStargate.logger().warn(videoErrorMessage(ex.getMessage()));
            }
            if (display.video == null) showStillImage(display);
        }
        plugin.executeDelayed(remaining / 1000f, () -> {
            if (active.get(uid) == display && !arrivals.containsKey(uid)) {
                remove(uid, player);
            }
        });
    }

    public void videoEvent(PlayerUIVideoEvent event) {
        Display display = active.get(event.getPlayer().getUID());
        if (display == null || display.video != event.getUIElement()) return;
        if (event.getEventType() == PlayerUIVideoEvent.Type.Error) {
            OZStargate.logger().warn(videoErrorMessage(event.getErrorMessage()));
            clearVideo(display);
            showStillImage(display);
        }
    }

    private void showStillImage(Display display) {
        OZUIElement still = new OZUIElement();
        configureFullscreen(still);
        still.style.backgroundImage.set(image);
        still.style.backgroundImageScaleMode.set(ScaleMode.StretchToFill);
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
            if (video != null) {
                display.screen.removeChild(video);
            }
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
            if (active.get(uid) == display) remove(uid, player);
        }
    }

    public void remove(Player player) {
        if (player == null) return;
        remove(player.getUID(), player);
    }

    private void remove(String uid, Player player) {
        Display display = active.remove(uid);
        if (display != null) {
            clearVideo(display);
            if (player.isConnected()) player.removeUIElement(display.screen);
        }
    }

    public void close() {
        for (Pending pending : java.util.List.copyOf(arrivals.values())) complete(pending.player());
        for (Player player : net.risingworld.api.Server.getAllPlayers()) remove(player);
        active.clear();
        image.dispose();
    }
}
