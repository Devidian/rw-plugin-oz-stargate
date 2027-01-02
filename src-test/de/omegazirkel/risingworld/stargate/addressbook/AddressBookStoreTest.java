package de.omegazirkel.risingworld.stargate.addressbook;

import static org.junit.Assert.*;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import de.omegazirkel.risingworld.stargate.network.LocalGateStore;
import net.risingworld.api.utils.Quaternion;
import net.risingworld.api.utils.Vector3f;

public class AddressBookStoreTest {
    @Test public void localSpawnOrderSurvivesLegacyImportRelayAndNetworkChanges() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            LocalGateStore gates = new LocalGateStore(db);
            gates.initialize();
            for (String id : List.of("Z", "A", "B")) {
                gates.save(id, new Vector3f(1, 2, 3), new Quaternion(0, 0, 0, 1));
            }
            try (var sql = db.createStatement()) {
                sql.execute("CREATE TABLE stargate_address_book(network_code TEXT, player_uid TEXT, gate_id TEXT, pending INTEGER DEFAULT 1, PRIMARY KEY(network_code,player_uid,gate_id))");
                sql.execute("INSERT INTO stargate_address_book VALUES ('old','alice','remote',0),('old','alice','Z',1),('old','alice','A',1),('new','alice','Z',0)");
            }
            AddressBookStore book = new AddressBookStore(db);
            book.initialize();
            assertEquals(List.of("Z", "A"), book.knownLocal("alice"));
            book.learn("old", "bob", "B");
            book.learn("old", "alice", "B");
            book.migrateLocalGates("old", "new", List.of("A", "B", "Z"));
            book.replace("new", "alice", List.of("A", "B", "Z"));
            book.initialize();
            assertEquals(List.of("Z", "A", "B"), book.knownLocal("alice"));
            assertEquals(List.of("B"), book.knownLocal("bob"));
            gates.delete("Z");
            assertEquals(List.of("A", "B"), book.knownLocal("alice"));
            assertTrue(book.knownLocal("unknown").isEmpty());
        }
    }

    @Test public void fallbackUsesOnlyDiscoveredGatesOwnedByThisWorld() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            LocalGateStore gates = new LocalGateStore(db);
            gates.initialize();
            AddressBookStore book = new AddressBookStore(db);
            book.initialize();
            for (String id : List.of("A", "B", "HIDDEN")) {
                gates.save(id, new Vector3f(1, 2, 3), new Quaternion(0, 0, 0, 1));
            }
            book.learn("LOCAL", "alice", "A");
            book.learn("OLD", "bob", "B");
            book.learn("NEW", "alice", "REMOTE");
            book.learn("NEW", "bob", "B");
            assertEquals(List.of("A"), book.knownLocal("alice"));
            assertEquals(List.of("A", "B"), book.discoveredLocal());
            gates.delete("B");
            assertEquals(List.of("A"), book.discoveredLocal());
        }
    }

    @Test public void emptyExistingBooksStayEmptyAndSyncIsScoped() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            LocalGateStore gates = new LocalGateStore(db); gates.initialize();
            AddressBookStore book = new AddressBookStore(db); book.initialize();
            assertEquals(List.of(), book.known("NET", "a"));
            assertTrue(book.learn("NET", "a", "AAAAAAAAAAAAAAAA"));
            assertFalse(book.learn("NET", "a", "AAAAAAAAAAAAAAAA"));
            assertEquals(List.of("AAAAAAAAAAAAAAAA"), book.pending("NET", "a"));
            assertEquals(List.of(), book.known("NET", "b"));
            assertEquals(List.of(), book.known("OTHER", "a"));
            book.learn("UNASSIGNED", "a", "CCCCCCCCCCCCCCCC");
            book.movePending("UNASSIGNED", "NET", "a");
            assertEquals(List.of(), book.known("UNASSIGNED", "a"));
            assertEquals(List.of("AAAAAAAAAAAAAAAA", "CCCCCCCCCCCCCCCC"), book.pending("NET", "a"));
            book.replace("NET", "a", List.of("AAAAAAAAAAAAAAAA", "BBBBBBBBBBBBBBBB"));
            assertEquals(List.of(), book.pending("NET", "a"));
            assertEquals(List.of("AAAAAAAAAAAAAAAA", "BBBBBBBBBBBBBBBB"), book.known("NET", "a"));
            book.replace("NET", "a", List.of("BBBBBBBBBBBBBBBB"));
            assertEquals(List.of("BBBBBBBBBBBBBBBB"), book.known("NET", "a"));
            book.setGateDetails("NET", "BBBBBBBBBBBBBBBB", "1234567890ABCDEF", "LOCAL00000000001", "Beta");
            assertEquals("1234567890ABCDEF", book.address("NET", "BBBBBBBBBBBBBBBB"));
            assertEquals("Beta", book.alias("NET", "BBBBBBBBBBBBBBBB"));
            assertEquals("Beta", book.aliasByAddress("NET", "1234567890ABCDEF"));
            assertEquals("LOCAL00000000001", book.localByAddress("NET", "1234567890ABCDEF"));
            book.remove("NET", "BBBBBBBBBBBBBBBB");
            assertNull(book.address("NET", "BBBBBBBBBBBBBBBB"));
        }
    }

    @Test public void localGateDeletionClearsEveryCachedCopy() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            LocalGateStore gates = new LocalGateStore(db); gates.initialize();
            gates.save("LOCAL00000000001", new Vector3f(1, 2, 3), new Quaternion(0, 0, 0, 1));
            AddressBookStore book = new AddressBookStore(db); book.initialize();
            book.learn("LOCAL", "a", "LOCAL00000000001");
            book.learn("LOCAL", "b", "LOCAL00000000001");
            gates.delete("LOCAL00000000001");
            assertEquals(List.of(), book.known("LOCAL", "a"));
            assertEquals(List.of(), book.known("LOCAL", "b"));
        }
    }

    @Test public void codeChangeMovesOnlyLocalGateEntriesAndPreservesNamesAndShares() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            LocalGateStore gates = new LocalGateStore(db); gates.initialize();
            String local = "LOCAL00000000001", remote = "AAAAAAAAAAAAAAAA";
            gates.save(local, new Vector3f(1, 2, 3), new Quaternion(0, 0, 0, 1));
            AddressBookStore book = new AddressBookStore(db); book.initialize();
            book.learn("OLD", "alice", local);
            book.learn("OLD", "alice", remote);
            book.replace("OLD", "alice", List.of(local, remote));
            book.setGateDetails("OLD", local, "BBBBBBBBBBBBBBBB", local, "Gate");
            book.setPersonalName("alice", local, "Home");
            book.setShare(42, "alice", 7, local, true);
            book.migrateLocalGates("OLD", "NEW", List.of(local));
            book.migrateLocalGates("OLD", "NEW", List.of(local));
            assertEquals(List.of(local), book.known("NEW", "alice"));
            assertEquals(List.of(local), book.pending("NEW", "alice"));
            assertEquals(List.of(remote), book.known("OLD", "alice"));
            book.replace("NEW", "alice", List.of());
            assertEquals(List.of(local), book.known("NEW", "alice"));
            book.replace("NEW", "alice", List.of(local));
            assertEquals(List.of(), book.pending("NEW", "alice"));
            assertEquals(List.of(local), book.knownLocal("alice"));
            assertEquals("BBBBBBBBBBBBBBBB", book.address("NEW", local));
            assertEquals("Home", book.personalName("alice", local));
            assertTrue(book.shared(42, 7, local));
            assertFalse(book.shared(42, 8, local));
        }
    }

    @Test public void currentNetworkSnapshotDropsStaleRemoteGatesButKeepsLocalGates() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            LocalGateStore gates = new LocalGateStore(db); gates.initialize();
            String local = "LOCAL00000000001", staleRemote = "AAAAAAAAAAAAAAAA";
            gates.save(local, new Vector3f(1, 2, 3), new Quaternion(0, 0, 0, 1));
            AddressBookStore book = new AddressBookStore(db); book.initialize();
            book.learn("NET", "alice", local);
            book.learn("NET", "alice", staleRemote);
            book.replace("NET", "alice", List.of(local, staleRemote));
            book.replace("NET", "alice", List.of());
            assertEquals(List.of(local), book.known("NET", "alice"));
            assertEquals(List.of(), book.pending("NET", "alice"));
        }
    }

    @Test public void allShareKeepsIndividualChoiceAfterSwitchingOff() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            new LocalGateStore(db).initialize();
            AddressBookStore book = new AddressBookStore(db); book.initialize();
            String gate = "LOCAL00000000001";
            book.setShare(42, "alice", 7, gate, true);
            book.setAllShared(42, "alice", 7, true);
            assertTrue(book.shared(42, 7, gate));
            assertTrue(book.allShared(42, 7));
            book.setAllShared(42, "alice", 7, false);
            assertTrue(book.shared(42, 7, gate));
            assertFalse(book.shared(42, 8, gate));
        }
    }

    @Test public void remoteGrantsAreExplicitIdempotentAndScopedToNetworkAndFaction() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            new LocalGateStore(db).initialize();
            AddressBookStore book = new AddressBookStore(db);
            book.initialize();
            String key = AddressBookService.remotePrefix("A") + "LOCAL00000000001";
            book.setAllShared(7, "alice", 3, true);
            assertFalse(book.shared(7, 3, key));
            book.setShare(7, "alice", 3, key, true);
            book.setShare(7, "alice", 3, key, true);
            assertEquals(2, book.shares(3).size());
            assertTrue(book.shared(7, 3, key));
            assertFalse(book.shared(7, 4, key));
            assertFalse(book.shared(7, 3, AddressBookService.remotePrefix("B") + "LOCAL00000000001"));
            assertTrue(book.known("A", "alice").isEmpty());
            book.setShare(7, "alice", 3, key, false);
            assertFalse(book.shared(7, 3, key));
        }
    }

    @Test public void bulkTogglePreservesOtherWorldMemberAndBookIncludingAutomaticGrants() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            LocalGateStore gates = new LocalGateStore(db);
            gates.initialize();
            AddressBookStore book = new AddressBookStore(db);
            book.initialize();
            String a = "LOCAL00000000001", b = "LOCAL00000000002", remote = "remote:1:A:other";
            for (String id : List.of(a, b)) {
                gates.save(id, new Vector3f(1, 2, 3), new Quaternion(0, 0, 0, 1));
                book.learn("A", "alice", id);
            }
            book.setShare(7, "alice", 3, a, true);
            book.setShare(7, "alice", 3, remote, true);
            book.setShare(8, "bob", 3, b, true);
            assertEquals(1, book.setWorldShares(7, "alice", 3, Set.of(a, b), true, false));
            assertEquals(0, book.setWorldShares(7, "alice", 3, Set.of(a, b), true, false));
            assertEquals(2, book.setWorldShares(7, "alice", 3, Set.of(a, b), true, true));
            assertEquals(Set.of(remote), book.sharedKeys(7, "alice", 3));
            book.setAllShared(7, "alice", 3, true);
            assertEquals(1, book.setWorldShares(7, "alice", 3, Set.of(remote), false, true));
            assertTrue(book.allShared(7, 3));
            assertEquals(1, book.setWorldShares(7, "alice", 3, Set.of(a), true, true));
            assertFalse(book.allShared(7, 3));
            assertEquals(Set.of(b), book.sharedKeys(7, "alice", 3));
            assertEquals(Set.of(b), book.sharedKeys(8, "bob", 3));
            assertEquals(Set.of(a, b), Set.copyOf(book.knownLocal("alice")));
        }
    }

    @Test public void bulkRollbackKeepsOriginalGrantsOnDatabaseFailure() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            new LocalGateStore(db).initialize();
            AddressBookStore book = new AddressBookStore(db);
            book.initialize();
            book.setShare(7, "alice", 3, "a", true);
            book.setShare(7, "alice", 3, "b", true);
            try (var stmt = db.createStatement()) {
                stmt.executeUpdate("CREATE TRIGGER blocked BEFORE DELETE ON stargate_faction_shares "
                        + "WHEN OLD.gate_id='b' BEGIN SELECT RAISE(ABORT,'blocked'); END");
            }
            try {
                book.setWorldShares(7, "alice", 3, new java.util.LinkedHashSet<>(List.of("a", "b")), true, true);
                fail("expected blocked second deletion");
            } catch (java.sql.SQLException expected) {
                assertTrue(expected.getMessage().contains("blocked"));
            }
            assertTrue(db.getAutoCommit());
            assertEquals(Set.of("a", "b"), book.sharedKeys(7, "alice", 3));
        }
    }
}
