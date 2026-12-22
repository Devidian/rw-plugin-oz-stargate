package de.omegazirkel.risingworld.stargate.addressbook;

import static org.junit.Assert.*;
import java.sql.DriverManager;
import org.junit.Test;
import de.omegazirkel.risingworld.stargate.network.LocalGateStore;
import de.omegazirkel.risingworld.stargate.visual.GateVisualStore;
import net.risingworld.api.utils.Quaternion;
import net.risingworld.api.utils.Vector3f;

public class StargateMapProviderTest {
    @Test public void onlyOwnLocallyPresentEntriesAndPersonalNames() throws Exception {
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            var gates = new LocalGateStore(db);
            gates.initialize();
            new GateVisualStore(db).initialize();
            var book = new AddressBookStore(db);
            book.initialize();
            String id = "LOCAL00000000001";
            String other = "LOCAL00000000002";
            for (String gate : new String[]{id, other})
                gates.save(gate, new Vector3f(1, 2, 3), new Quaternion(0, 0, 0, 1));
            book.learn("NET", "me", id);
            book.learn("OLD", "me", id);
            book.learn("NET", "me", "REMOTE");
            book.learn("NET", "other", other);
            book.setShare(11, "other", 7, other, true);
            book.setPersonalName("other", id, "Secret");
            gates.setAlias(id, "Public");
            assertTrue(book.mapGates("unknown", 0, 0, 5, 5).isEmpty());
            assertTrue(book.mapGates("me", 0, 0, 1, 5).isEmpty());
            var visible = book.mapGates("me", 1, 3, 5, 5);
            assertEquals(1, visible.size());
            assertEquals(id, visible.getFirst().id());
            assertNull(visible.getFirst().personal());
            gates.setGlobalAddress(id, "NETWORK000000001");
            book.setPersonalName("me", id, "Home");
            try (var statement = db.createStatement()) {
                statement.executeUpdate("INSERT INTO stargate_visuals(gate_id,pos_x,pos_y,pos_z,forward_x,forward_z) "
                        + "VALUES ('LOCAL00000000001',8,2,9,0,1)");
            }
            assertTrue(book.mapGates("me", 0, 0, 5, 5).isEmpty());
            var gate = book.mapGates("me", 8, 9, 12, 12).getFirst();
            assertEquals("network: NETWORK000000001\nlocal: " + id + "\nalias: Public\npersonal: Home",
                    StargateMapProvider.tooltip(gate, key -> key));
            gates.delete(id);
            assertTrue(book.mapGates("me", 0, 0, 12, 12).isEmpty());
        }
    }

    @Test public void streamerTooltipUsesSafeNamesAndHidesBothAddresses() {
        var gate = new AddressBookStore.MapGate("internal", 1, 1, "NETWORK000000001",
                "LOCAL00000000001", "Atlantis", "Saved LOCAL00000000001");
        assertEquals("Atlantis", StargateMapProvider.streamerTooltip(gate, "Unnamed gate"));
        var unnamed = new AddressBookStore.MapGate("internal", 1, 1, "NETWORK000000001",
                "LOCAL00000000001", "NETWORK000000001", "");
        assertEquals("Unnamed gate", StargateMapProvider.streamerTooltip(unnamed, "Unnamed gate"));
    }

    @Test public void tooltipHandlesAbsentValuesAndUntrustedText() {
        var gate = new AddressBookStore.MapGate("id", 1, 1, null, "LOCAL", "<b>A\nB", "");
        assertEquals("network: —\nlocal: LOCAL\nalias: ‹b›A B\npersonal: —",
                StargateMapProvider.tooltip(gate, key -> key));
    }
}
