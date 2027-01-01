package de.omegazirkel.risingworld.stargate.discovery;

import de.omegazirkel.risingworld.stargate.sector.SectorAddress;

/** Inclusive square around a local source, clipped to the active world limits. */
public record DiscoveryArea(SectorAddress source, int radius, int limit) {
    public boolean contains(SectorAddress sector) {
        return source != null && source.isWithinLimit(limit) && sector.isWithinLimit(limit)
                && Math.abs((long) sector.x() - source.x()) <= radius
                && Math.abs((long) sector.z() - source.z()) <= radius;
    }

    boolean canSearch(SectorAddress sector) {
        return contains(sector) && !sector.equals(source);
    }
}
