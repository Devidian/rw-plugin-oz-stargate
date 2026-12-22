package de.omegazirkel.risingworld.stargate.dhd;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public class DhdAddressFilterTest {
    private static final List<String> ADDRESSES = List.of("LOCAL123", "REMOTE456");
    private static final Map<String, String> ALIASES = Map.of("REMOTE456", "Atlantis");
    private static final Map<String, String> NAMES = Map.of("LOCAL123", "Zuhause");
    private static final Set<String> LOCAL = Set.of("LOCAL123");

    @Test public void networkIsVisibleByDefaultAndCanBeHidden() {
        assertEquals(ADDRESSES, DhdAddressFilter.visible(ADDRESSES, ALIASES, NAMES, LOCAL, true, ""));
        assertEquals(List.of("LOCAL123"), DhdAddressFilter.visible(ADDRESSES, ALIASES, NAMES, LOCAL, false, ""));
    }

    @Test public void streamerSearchOnlyMatchesSafeNamesAndRetainsEachGate() {
        var addresses = List.of("LOCAL00000000001", "NETWORK000000001", "NETWORK000000002");
        var aliases = Map.of(addresses.get(0), "Atlantis", addresses.get(1), "Atlantis",
                addresses.get(2), "Copied NETWORK000000001");
        assertEquals(addresses, DhdAddressFilter.visible(addresses, aliases, Map.of(), Set.of(), true, "", false));
        assertEquals(addresses.subList(0, 2),
                DhdAddressFilter.visible(addresses, aliases, Map.of(), Set.of(), true, "atlantis", false));
        assertEquals(List.of(), DhdAddressFilter.visible(addresses, aliases, Map.of(), Set.of(), true, "network", false));
        assertEquals(List.of(), DhdAddressFilter.visible(addresses, aliases, Map.of(), Set.of(), true, "copied", false));
    }

    @Test public void matchesAddressAliasAndPersonalNameWithNetworkSwitch() {
        assertEquals(List.of("REMOTE456"), DhdAddressFilter.visible(ADDRESSES, ALIASES, NAMES, LOCAL, true, "remote"));
        assertEquals(List.of("REMOTE456"), DhdAddressFilter.visible(ADDRESSES, ALIASES, NAMES, LOCAL, true, "atlantis"));
        assertEquals(List.of("LOCAL123"), DhdAddressFilter.visible(ADDRESSES, ALIASES, NAMES, LOCAL, true, "zuhause"));
        assertEquals(List.of(), DhdAddressFilter.visible(ADDRESSES, ALIASES, NAMES, LOCAL, false, "atlantis"));
        assertEquals(ADDRESSES, DhdAddressFilter.visible(ADDRESSES, ALIASES, NAMES, LOCAL, true, "  "));
    }
}
