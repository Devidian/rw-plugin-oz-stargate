package de.omegazirkel.risingworld.stargate.dhd;

import static de.omegazirkel.risingworld.stargate.dhd.GateVisibility.*;
import static org.junit.Assert.*;
import org.junit.Test;

public class GateVisibilityTest {
    @Test public void adminRequiresCurrentPermissionPreferenceAndLocalOwnership() {
        for (int mask = 0; mask < 8; mask++) {
            var result = resolve(false, false, (mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0);
            assertEquals(mask == 7 ? ADMIN : UNKNOWN, result);
            assertFalse(result.discoverOnOpen());
        }
    }

    @Test public void grantRevocationFallsBackToEyeOrUnknown() {
        assertEquals(FACTION, resolve(false, true, true, true, true));
        assertTrue(FACTION.discoverOnOpen());
        assertEquals(ADMIN, resolve(false, false, true, true, true));
        assertEquals(UNKNOWN, resolve(false, false, true, false, true));
        assertEquals(FACTION, resolve(false, true, false, false, false));
    }

    @Test public void enteringDestinationTakesPriorityOverBothMarkers() {
        assertEquals(ADMIN, resolve(false, false, true, true, true));
        assertEquals(KNOWN, resolve(true, false, true, true, true));
        assertEquals(KNOWN, resolve(true, true, true, true, true));
        assertTrue(KNOWN.discoverOnOpen());
    }
}
