package de.omegazirkel.risingworld.stargate.dhd;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import de.omegazirkel.risingworld.stargate.ui.GatePresentation;

/** One result set for DHD display, page navigation, selection and dialing. */
final class DhdAddressFilter {
    private DhdAddressFilter() { }

    static List<String> visible(List<String> addresses, Map<String, String> aliases,
            Map<String, String> personalNames, Set<String> localAddresses,
            boolean showNetwork, String search) {
        return visible(addresses, aliases, personalNames, localAddresses, showNetwork, search, true);
    }

    static List<String> visible(List<String> addresses, Map<String, String> aliases,
            Map<String, String> personalNames, Set<String> localAddresses,
            boolean showNetwork, String search, boolean showAddresses) {
        String query = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return addresses.stream().filter(address ->
                (showNetwork || localAddresses.contains(address))
                && (query.isEmpty() || (showAddresses && address.toLowerCase(Locale.ROOT).contains(query))
                    || matches(aliases.get(address), query, showAddresses)
                    || matches(personalNames.get(address), query, showAddresses)))
                .toList();
    }

    private static boolean matches(String name, String query, boolean showAddresses) {
        return name != null && (showAddresses || GatePresentation.safeName(name))
                && name.toLowerCase(Locale.ROOT).contains(query);
    }
}
