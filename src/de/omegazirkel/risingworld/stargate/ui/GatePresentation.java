package de.omegazirkel.risingworld.stargate.ui;

import java.util.regex.Pattern;
import de.omegazirkel.risingworld.tools.I18n;
import net.risingworld.api.objects.Player;

/** Redaction for player-visible gate names. Routing continues to use the original gate identifier. */
public final class GatePresentation {
    private static final Pattern ADDRESS = Pattern.compile("(?i)[a-z0-9]{16}");

    private GatePresentation() { }

    public static String label(I18n i18n, Player player, String personal, String alias) {
        return name(personal, alias, i18n.get("tc.stargate.streamer.unnamed", player));
    }

    public static String name(String personal, String alias, String unnamed) {
        if (safeName(personal)) return personal;
        if (safeName(alias)) return alias;
        return unnamed;
    }

    public static boolean safeName(String value) {
        return value != null && !value.isBlank() && !ADDRESS.matcher(value).find();
    }
}
