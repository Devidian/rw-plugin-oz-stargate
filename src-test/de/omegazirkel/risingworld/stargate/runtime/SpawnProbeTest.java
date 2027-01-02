package de.omegazirkel.risingworld.stargate.runtime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import net.risingworld.api.utils.SpawnPointType;

public class SpawnProbeTest {
    @Test public void redirectsOnlyUncancelledDefault() {
        for (SpawnPointType type : SpawnPointType.values()) {
            assertEquals(type == SpawnPointType.Default, StargatePlayerEventHandler.isWilderness(type, false));
            assertFalse(StargatePlayerEventHandler.isWilderness(type, true));
        }
        assertFalse(StargatePlayerEventHandler.isWilderness(null, false));
    }
}
