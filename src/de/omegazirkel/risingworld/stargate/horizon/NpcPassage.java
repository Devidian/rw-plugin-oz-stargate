package de.omegazirkel.risingworld.stargate.horizon;

import net.risingworld.api.utils.Vector3f;

/** Test the motion segment against a thin horizon, including crossings between samples. */
final class NpcPassage {
    private double start;
    private double end = 1;

    static boolean entered(HorizonZone zone, Vector3f old, Vector3f position) {
        if (zone.contains(old.x, old.y, old.z)) return false;
        if (zone.contains(position.x, position.y, position.z)) return true;
        NpcPassage segment = new NpcPassage();
        if (zone.aligned() != null) return segment.intersectsRing(zone.aligned(), old, position);
        return segment.clip(old.x, position.x, zone.minX(), zone.maxX())
                && segment.clip(old.y, position.y, zone.minY(), zone.maxY())
                && segment.clip(old.z, position.z, zone.minZ(), zone.maxZ());
    }

    private boolean clip(double from, double to, double min, double max) {
        if (from == to) return from >= min && from <= max;
        double a = (min - from) / (to - from);
        double b = (max - from) / (to - from);
        start = Math.max(start, Math.min(a, b));
        end = Math.min(end, Math.max(a, b));
        return start <= end;
    }

    private boolean intersectsRing(AlignedPassage ring, Vector3f old, Vector3f position) {
        if (!clip(ring.depth(old.x, old.z), ring.depth(position.x, position.z),
                -AlignedPassage.HALF_DEPTH, AlignedPassage.HALF_DEPTH)) return false;
        // Find the closest point to the ring center within the clipped depth interval.
        double side = ((double) old.x - ring.x()) * ring.forwardZ() - ((double) old.z - ring.z()) * ring.forwardX();
        double height = (double) old.y + AlignedPassage.BODY_CENTRE - ring.y();
        double ds = ((double) position.x - old.x) * ring.forwardZ() - ((double) position.z - old.z) * ring.forwardX();
        double dh = (double) position.y - old.y;
        double lengthSquared = ds * ds + dh * dh;
        double time = lengthSquared == 0 ? start : Math.clamp(-(side * ds + height * dh) / lengthSquared, start, end);
        side += time * ds;
        height += time * dh;
        return side * side + height * height <= (double) AlignedPassage.RADIUS * AlignedPassage.RADIUS;
    }
}
