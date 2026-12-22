package de.omegazirkel.risingworld.stargate.addressbook;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import de.omegazirkel.risingworld.stargate.ui.GatePresentation;
import de.omegazirkel.risingworld.stargate.ui.StargatePlayerPluginSettings;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.bridge.MapLayers;
import de.omegazirkel.risingworld.tools.bridge.MapLayers.*;
import net.risingworld.api.Plugin;
import net.risingworld.api.objects.Player;

/** Read-only local projection. Never initiates dialing or relay synchronization. */
public final class StargateMapProvider implements Provider {
    private static final String LAYER = "gates";
    private final AddressBookStore book;
    private final I18n language;

    private StargateMapProvider(AddressBookStore book, I18n language) {
        this.book = book;
        this.language = language;
    }

    public static AutoCloseable register(Plugin owner, AddressBookStore book, I18n language) {
        return MapLayers.register(owner, "stargate", new StargateMapProvider(book, language));
    }

    public static void invalidate(AutoCloseable registration) {
        if (registration instanceof Source source) source.invalidate();
    }

    @Override public List<Layer> layers(Player viewer) {
        return List.of(new Layer(LAYER, language.get("tc.stargate.map.layer", viewer), Visibility.ALWAYS_VISIBLE));
    }

    @Override public List<Element> elements(Player viewer, String layer, Viewport view) {
        if (viewer == null || !LAYER.equals(layer)) return List.of();
        List<Element> result = new ArrayList<>();
        Function<String, String> label = key -> language.get("tc.stargate.map." + key, viewer);
        boolean streamer = StargatePlayerPluginSettings.streamerMode(viewer);
        try {
            for (var gate : book.mapGates(viewer.getUID(), view.minX(), view.minZ(), view.maxX(), view.maxZ())) {
                result.add(new Element(gate.id(), new Point(gate.x(), gate.z()), 0x5695FFFF, null,
                        streamer ? streamerTooltip(gate, language.get("tc.stargate.streamer.unnamed", viewer))
                                : tooltip(gate, label), false));
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot load local Stargate address book", failure);
        }
        return result;
    }

    static String tooltip(AddressBookStore.MapGate gate, Function<String, String> label) {
        return label.apply("network") + ": " + plain(gate.network())
                + "\n" + label.apply("local") + ": " + plain(gate.local())
                + "\n" + label.apply("alias") + ": " + plain(gate.alias())
                + "\n" + label.apply("personal") + ": " + plain(gate.personal());
    }

    static String streamerTooltip(AddressBookStore.MapGate gate, String unnamed) {
        return plain(GatePresentation.name(gate.personal(), gate.alias(), unnamed));
    }

    private static String plain(String value) {
        if (value == null || value.isBlank()) return "—";
        return value.replace('<', '‹').replace('>', '›').replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]", " ").trim();
    }
}
