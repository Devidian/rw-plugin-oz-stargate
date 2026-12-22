package de.omegazirkel.risingworld.stargate.arrival;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.sql.DriverManager;
import java.util.List;

import org.junit.Test;

import de.omegazirkel.risingworld.stargate.transfer.TransferService;
import de.omegazirkel.risingworld.stargate.transfer.TransferStore;

public class FirstArrivalServiceTest {
    @Test public void prioritizesEligibleGatesBeforeOriginFallback() {
        List<String> none = List.of();
        var free = List.of("free");
        var incoming = List.of("incoming");
        var origin = List.of("origin");
        assertEquals("free", FirstArrivalService.chooseGate(free, incoming, origin, none));
        assertEquals("incoming", FirstArrivalService.chooseGate(none, incoming, origin, none));
        assertEquals("origin", FirstArrivalService.chooseGate(none, none, origin, none));
        assertEquals("origin", FirstArrivalService.chooseGate(none, none, none, origin));
        assertNull(FirstArrivalService.chooseGate(none, none, none, none));
    }

    @Test public void cancelledAndCompletedTransfersDoNotTriggerNewEntryMedia() throws Exception {
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            var store = new TransferStore(db);
            store.initialize();
            var service = new TransferService(null, store, null, null, null, null);
            store.insert(new TransferStore.Transfer("out", "uid", "OUT", "PREPARED", "a", "b", "{}", 0));
            assertNull(service.incomingId("uid"));
            store.insert(new TransferStore.Transfer("in", "uid", "IN", "PREPARED", "a", "b", "{}", 0));
            assertEquals("in", service.incomingId("uid"));
            assertNull(service.incomingId("other"));
            store.transition("in", "PREPARED", "CANCELLED");
            assertNull(service.incomingId("uid"));
            store.insert(new TransferStore.Transfer("second", "uid", "IN", "APPLYING", "a", "b", "{}", 0));
            assertEquals("second", service.incomingId("uid"));
            store.markArrivalPending("uid", "second");
            store.transition("second", "APPLYING", "APPLIED");
            assertEquals("second", service.incomingId("uid"));
            store.clearPendingArrival("uid", "second");
            assertNull(service.incomingId("uid"));
        }
    }
}
