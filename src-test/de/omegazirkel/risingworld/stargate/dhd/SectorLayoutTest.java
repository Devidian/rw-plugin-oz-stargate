package de.omegazirkel.risingworld.stargate.dhd;

import static org.junit.Assert.*;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;
import org.junit.Test;
import java.util.List;
import java.util.Set;

public class SectorLayoutTest {
    @Test public void radiusAndWorldLimitMatchDiscoveryWithoutConsultingOccupancy() {
        var source = new SectorAddress(-2, 1);
        var area = new SectorLayout(source, 5, 5);
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) {
            boolean expected = Math.abs(x + 2) <= 5 && Math.abs(z - 1) <= 5 && Math.abs(x) <= 5 && Math.abs(z) <= 5;
            assertEquals(expected, area.inside(x, z));
        }
        assertFalse(new SectorLayout(null, 50, -1).inside(0, 0));
        assertFalse(new SectorLayout(source, 50, 1).inside(0, 0));
        assertTrue(new SectorLayout(source, 50, -1).inside(-52, 1));
        assertTrue(new SectorLayout(source, 50, -1).inside(-52, 51));
        assertFalse(new SectorLayout(source, 50, -1).inside(-52, 52));
    }

    @Test public void viewportUsesEastAndNorthAndBoundsOversizedReports() {
        assertTrue(SectorLayout.left(1) > SectorLayout.left(0));
        assertTrue(SectorLayout.top(1) < SectorLayout.top(0));
        var window = SectorLayout.Window.around(SectorLayout.left(-123), SectorLayout.top(45), 600, 400);
        assertEquals(-123, (window.left() + window.right()) / 2);
        assertEquals(45, (window.bottom() + window.top()) / 2);
        window = SectorLayout.Window.around(0, 0, Float.POSITIVE_INFINITY, Float.MAX_VALUE);
        assertTrue(window.right() - window.left() <= 66);
        assertTrue(window.top() - window.bottom() <= 50);
    }

    @Test public void unsupportedRegionsRemainNeutral() {
        assertEquals(SectorOverlay.color(null), SectorOverlay.color("unrecognized"));
        assertEquals(6, java.util.stream.Stream.of("Default", "Dry", "Snow", "Ocean", "_Volcanic", "")
                .map(SectorOverlay::color).distinct().count());
    }

    @Test public void bulkStateCountsOnlyEligibleDisplayedAddresses() {
        var world = List.of("mapped", "unmapped", "transient");
        var eligible = Set.of("mapped", "unmapped", "elsewhere");
        assertEquals(SectorOverlay.WorldAction.DISABLED, SectorOverlay.worldAction(world, Set.of(), Set.of()));
        assertEquals(SectorOverlay.WorldAction.SHARE, SectorOverlay.worldAction(world, eligible, Set.of()));
        assertEquals(SectorOverlay.WorldAction.SHARE, SectorOverlay.worldAction(world, eligible, Set.of("mapped")));
        assertEquals(SectorOverlay.WorldAction.REVOKE,
                SectorOverlay.worldAction(world, eligible, Set.of("mapped", "unmapped")));
    }

    @Test public void countdownWarnsOnlyDuringLastTenSeconds() {
        assertEquals(SectorOverlay.countdownColor(11), SectorOverlay.countdownColor(0));
        assertEquals(SectorOverlay.countdownColor(1), SectorOverlay.countdownColor(10));
        assertNotEquals(SectorOverlay.countdownColor(10), SectorOverlay.countdownColor(11));
    }
}
