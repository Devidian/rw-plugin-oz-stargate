package de.omegazirkel.risingworld.stargate.web;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TravelVideoRouteTest {
    private static final String PATH = "/plugins/oz---stargate/media/wormhole-v1.mp4";

    @Test
    public void overrideWinsEvenWhenNativeRouteIsUnavailable() {
        String override = "https://video.example.org/alternate.mp4?token=abc";
        assertEquals(override, TravelVideoRoute.resolveUrl(override, PATH, "https://game.example.org/rw"));
        assertEquals(override, TravelVideoRoute.resolveUrl(override, null, ""));
    }

    @Test
    public void bundledClipUsesNativePathOrExplicitPublicBase() {
        assertEquals(PATH, TravelVideoRoute.resolveUrl("", PATH, ""));
        assertEquals("https://game.example.org:8443/rw" + PATH,
                TravelVideoRoute.resolveUrl("", PATH, "https://game.example.org:8443/rw/"));
    }

    @Test
    public void unavailableAndInvalidConfigurationsUseStillImage() {
        assertEquals("", TravelVideoRoute.resolveUrl("", null, "https://game.example.org"));
        assertEquals("", TravelVideoRoute.resolveUrl("file:///wrong.mp4", PATH, ""));
        assertEquals("", TravelVideoRoute.resolveUrl("", PATH, "https://game.example.org/rw?wrong=1"));
        assertEquals("", TravelVideoRoute.resolveUrl("", PATH, "https://game.example.org:99999"));
    }
}
