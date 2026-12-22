package de.omegazirkel.risingworld.stargate.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import net.risingworld.api.ui.UITarget;

public class TravelScreenServiceTest {
    @Test
    public void keepsOriginalDeadlineAcrossServers() {
        long start = 1_000_000L;
        assertEquals(10_000L, TravelScreenService.remainingMs(start, start));
        assertEquals(4_000L, TravelScreenService.remainingMs(start, start + 6_000L));
        assertEquals(0L, TravelScreenService.remainingMs(start, start + 10_000L));
        assertEquals(0L, TravelScreenService.remainingMs(start, start + 12_000L));
    }

    @Test
    public void loadingScreenFollowsConnectionLifecycleAndMediaPreference() {
        assertTrue(TravelScreenService.canDisplay(UITarget.LoadingScreen, TravelScreenMode.VIDEO, 0));
        assertTrue(TravelScreenService.canDisplay(UITarget.LoadingScreen, TravelScreenMode.IMAGE, 0));
        assertFalse(TravelScreenService.canDisplay(UITarget.LoadingScreen, TravelScreenMode.OFF, 0));
        assertFalse(TravelScreenService.canDisplay(UITarget.HUD, TravelScreenMode.VIDEO, 0));
        assertTrue(TravelScreenService.canDisplay(UITarget.HUD, TravelScreenMode.VIDEO, 1));
    }

    @Test
    public void reportsPlaybackFailureWithoutExposingTheVideoUrl() {
        assertEquals("Stargate travel video playback failed: VideoPlayer cannot play url : [video URL]",
                TravelScreenService.videoErrorMessage("VideoPlayer cannot play url : https://example.invalid/video.mp4?token=secret"));
        assertEquals("Stargate travel video playback failed", TravelScreenService.videoErrorMessage(null));
    }

    @Test
    public void rejectsAbsentOrFutureTimestamp() {
        assertEquals(0L, TravelScreenService.remainingMs(0L, 1_000_000L));
        assertEquals(0L, TravelScreenService.remainingMs(1_002_000L, 1_000_000L));
    }
}
