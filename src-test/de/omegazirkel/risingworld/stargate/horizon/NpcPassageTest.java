package de.omegazirkel.risingworld.stargate.horizon;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import net.risingworld.api.utils.Vector3f;

public class NpcPassageTest {
    private final HorizonZone box = new HorizonZone("A", -1, 0, -.2f, 1, 3, .2f);

    @Test public void outsideToInsideAndFastCrossingsTriggerOnce() {
        Vector3f near = new Vector3f(0, 1, -2);
        Vector3f inside = new Vector3f(0, 1, 0);
        Vector3f far = new Vector3f(0, 1, 2);
        assertTrue(NpcPassage.entered(box, near, inside));
        assertFalse(NpcPassage.entered(box, inside, inside));
        assertFalse(NpcPassage.entered(box, inside, far));
        assertTrue(NpcPassage.entered(box, near, far));
        assertTrue(NpcPassage.entered(box, far, near));
        assertFalse(NpcPassage.entered(box, near, new Vector3f(3, 1, 2)));
    }

    @Test public void firstAreaEventAtGroundLevelNeedsNoEarlierSample() {
        HorizonZone gate = new AlignedPassage(0, 6.15f, 0, 0, 1).zone("A");
        Vector3f outside = new Vector3f(0, 0, -1);
        Vector3f boundary = new Vector3f(0, 0, gate.minZ());
        assertTrue(NpcPassage.entered(gate, outside, boundary));
        assertFalse(NpcPassage.entered(gate, boundary, new Vector3f(0, 0, 0)));
        assertFalse(NpcPassage.entered(gate, new Vector3f(3, 0, -1), new Vector3f(3, 0, gate.minZ())));
    }

    @Test public void rotatedRingRejectsFrameAndPassesThroughTheAperture() {
        AlignedPassage ring = new AlignedPassage(0, 6.15f, 0, 1, 1);
        HorizonZone zone = ring.zone("A");
        float y = ring.y() - AlignedPassage.BODY_CENTRE;
        assertTrue(NpcPassage.entered(zone, new Vector3f(-2, y, -2), new Vector3f(2, y, 2)));
        assertFalse(NpcPassage.entered(zone, new Vector3f(-2, y + 5, -2), new Vector3f(2, y + 5, 2)));
        assertFalse(NpcPassage.entered(zone, new Vector3f(-3, y, 3), new Vector3f(-4, y, 4)));
        assertFalse(NpcPassage.entered(zone, new Vector3f(0, y, 0), new Vector3f(2, y, 2)));
        assertTrue(NpcPassage.entered(zone, new Vector3f(-5, y, 5), new Vector3f(5, y, -5)));
    }
}
