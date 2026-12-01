package de.omegazirkel.risingworld.stargate.ui;

/** Player-selected presentation for a Stargate passage. */
public enum TravelScreenMode {
    VIDEO, IMAGE, OFF;

    public boolean visible() {
        return this != OFF;
    }

    public static TravelScreenMode fromValue(String value, TravelScreenMode fallback) {
        return switch (value) {
            case "VIDEO" -> VIDEO;
            case "IMAGE" -> IMAGE;
            case "OFF" -> OFF;
            case null, default -> fallback;
        };
    }
}
