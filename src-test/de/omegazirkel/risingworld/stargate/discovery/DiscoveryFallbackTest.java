package de.omegazirkel.risingworld.stargate.discovery;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.Set;
import org.junit.Test;

public class DiscoveryFallbackTest {
    @Test public void aDifferentKnownSourceWithAnOpportunityBlocksFallback() throws Exception {
        assertEquals(List.of(), DiscoveryService.fallbackTargets(Set.of("A", "B"), List.of("A", "B", "C"),
                "B"::equals, id -> true));
    }

    @Test public void prefersAccessibleSourcesWithFurtherOpportunities() throws Exception {
        List<String> gates = List.of("A", "B", "C", "D", "E");
        assertEquals(List.of("C", "D"), DiscoveryService.fallbackTargets(Set.of("A"), gates,
                Set.of("C", "D", "E")::contains, id -> !id.equals("E")));
        assertEquals(List.of("B"), DiscoveryService.fallbackTargets(Set.of("A", "C", "D"), gates,
                "E"::equals, id -> !id.equals("E")));
    }

    @Test public void exhaustedWorldOrInaccessibleTargetsProduceNoAward() throws Exception {
        assertEquals(List.of(), DiscoveryService.fallbackTargets(Set.of("A", "B"), List.of("A", "B", "C"),
                id -> false, id -> !id.equals("C")));
    }
}
