package de.omegazirkel.risingworld.stargate.dhd;

import de.omegazirkel.risingworld.stargate.sector.SectorAddress;
import de.omegazirkel.risingworld.stargate.discovery.DiscoveryArea;

/** Coordinates are independent of gate occupancy, including the discovery outline. */
record SectorLayout(SectorAddress source, int radius, int limit) {
    static final int STEP = 100;
    static final int ORIGIN = 32768;

    static float left(int x) { return ORIGIN + (float)x * STEP; }
    static float top(int z) { return ORIGIN - (float)z * STEP; }

    boolean inside(int x, int z) {
        return new DiscoveryArea(source, radius, limit).contains(new SectorAddress(x, z));
    }

    record Window(int left, int right, int bottom, int top) {
        static Window around(float x, float y, float width, float height) {
            // Bound even malformed viewport reports. Native zoom limits keep normal screens within this range.
            int cx = Math.clamp(Math.round((x - ORIGIN) / STEP), -1000000, 1000000);
            int cz = Math.clamp(Math.round((ORIGIN - y) / STEP), -1000000, 1000000);
            int w = Math.clamp((int)Math.ceil(width / (2 * STEP)), 1, 32) + 1;
            int h = Math.clamp((int)Math.ceil(height / (2 * STEP)), 1, 24) + 1;
            return new Window(cx - w, cx + w, cz - h, cz + h);
        }
    }
}
