package de.omegazirkel.risingworld.stargate.arrival;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import org.junit.Test;

public class FirstArrivalStoreTest {
    @Test public void onlyTheOriginalIncomingTransferMayInitializeTheDefault() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            FirstArrivalStore visits = new FirstArrivalStore(db);
            visits.initialize();
            assertNull(visits.visit("new"));
            visits.pendingTransfer("new", "first");
            visits.pendingTransfer("new", "later");
            FirstArrivalStore reopened = new FirstArrivalStore(db);
            assertTrue(reopened.visit("new").awaiting("first"));
            assertFalse(reopened.visit("new").awaiting("later"));
            visits.arm("new", true);
            assertTrue(visits.visit("new").awaiting("first"));
            visits.done("new");
            assertEquals("DONE", visits.visit("new").state());
            visits.pendingTransfer("new", "later");
            assertFalse(visits.visit("new").awaiting("first"));
            visits.arm("new", false);
            assertEquals("DONE", visits.visit("new").state());
        }
    }

    @Test public void regularFirstVisitSurvivesReconnectAndReload() throws Exception {
        String url = "jdbc:sqlite:file:first-arrival-test?mode=memory&cache=shared";
        try (Connection db = DriverManager.getConnection(url); Connection second = DriverManager.getConnection(url)) {
            FirstArrivalStore first = new FirstArrivalStore(db);
            first.initialize();
            first.arm("uid", false);
            FirstArrivalStore reopened = new FirstArrivalStore(second);
            reopened.initialize();
            assertEquals("ARRIVING", reopened.visit("uid").state());
            assertFalse(reopened.visit("uid").wasInvisible());
            reopened.done("uid");
            assertEquals("DONE", first.visit("uid").state());
        }
    }
}
