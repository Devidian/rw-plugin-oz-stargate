package de.omegazirkel.risingworld.stargate.dhd;

enum GateVisibility {
    KNOWN, FACTION, ADMIN, UNKNOWN;

    static GateVisibility resolve(boolean known, boolean shared,
            boolean local, boolean admin, boolean enabled) {
        if (known) return KNOWN;
        if (shared) return FACTION;
        return local && admin && enabled ? ADMIN : UNKNOWN;
    }

    boolean discoverOnOpen() { return this != ADMIN && this != UNKNOWN; }
}
