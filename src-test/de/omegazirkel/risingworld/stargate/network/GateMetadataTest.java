package de.omegazirkel.risingworld.stargate.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.sql.DriverManager;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.google.gson.JsonParser;

import de.omegazirkel.risingworld.stargate.network.GateNetworkClient.GateMetadata;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient.WorldInfo;
import de.omegazirkel.risingworld.stargate.sector.LocalSectorStore;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;
import net.risingworld.api.utils.Quaternion;
import net.risingworld.api.utils.Vector3f;

public class GateMetadataTest {
    @Test public void existingGateKeepsAddressAndSectorAcrossMetadataMigration() throws Exception {
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            LocalGateStore gates = new LocalGateStore(db);
            LocalSectorStore sectors = new LocalSectorStore(db);
            gates.initialize();
            sectors.initialize();
            SectorAddress sector = new SectorAddress(-3, 5);
            sectors.saveGateWithSetup(gates, "LOCAL00000000001", new Vector3f(1, 2, 3),
                    new Quaternion(0, 0, 0, 1), sector, () -> { });
            gates.setAlias("LOCAL00000000001", "First");
            try (var statement = db.createStatement()) {
                statement.executeUpdate("DROP TRIGGER stargate_gate_metadata_delete");
                statement.executeUpdate("DROP TABLE stargate_gate_metadata");
            }
            gates.initialize();
            var metadata = gates.metadata();
            assertEquals(new GateMetadata("", sector, null, null), metadata.local("LOCAL00000000001"));
            assertTrue(metadata.updateLocal("LOCAL00000000001", "Temperate", null));
            assertTrue(metadata.updateLocal("LOCAL00000000001", null, "Forest"));
            assertFalse(metadata.updateLocal("LOCAL00000000001", "Temperate", "Forest"));
            assertFalse(metadata.updateLocal("LOCAL00000000001", null, null));
            assertTrue(metadata.updateLocal("LOCAL00000000001", "Desert", null));
            assertEquals(new GateMetadata("", sector, "Desert", "Forest"), metadata.local("LOCAL00000000001"));
            assertEquals("First", gates.alias("LOCAL00000000001"));
            assertEquals("LOCAL00000000001", gates.localAddress("LOCAL00000000001"));
            gates.delete("LOCAL00000000001");
            assertNull(metadata.local("LOCAL00000000001"));
            assertFalse(metadata.updateLocal("LOCAL00000000001", "Desert", "Forest"));
        }
    }

    @Test public void networkCacheRetainsOfflineWorldsAndIsolatesNetworks() throws Exception {
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            var gates = new LocalGateStore(db);
            gates.initialize();
            var cache = gates.metadata();
            var world = new WorldInfo("remote", "West", true);
            cache.updateWorlds("network", List.of(world));
            var data = new GateMetadata("remote", new SectorAddress(1, -3), "Desert", "Dunes");
            cache.updateRemote("network", "id", data);
            cache.updateRemote("network", "id", new GateMetadata("remote", null, null, null));
            var reopened = new GateMetadataStore(db);
            reopened.initialize();
            assertEquals(List.of(new WorldInfo("remote", "West", false)), reopened.worlds("network"));
            assertEquals(data, reopened.remote("network", "id"));
            assertNull(reopened.remote("other", "id"));
            assertTrue(reopened.worlds("other").isEmpty());
            reopened.updateWorlds("network", List.of());
            assertNull(reopened.remote("network", "id"));
        }
    }

    @Test public void olderPeersAndPartialCoordinatesRemainUnmapped() {
        var old = JsonParser.parseString("{\"gateId\":\"id\"}").getAsJsonObject();
        assertNull(GateMetadataProtocol.read(old));
        assertNull(GateMetadataProtocol.worlds(old, "local"));
        assertEquals(Map.of("gateId", "id"), GateMetadataProtocol.payload("id", null));
        var partial = JsonParser.parseString("""
                {"serverId":"remote","sectorX":3,"sectorZ":null,"region":"Water"}
                """).getAsJsonObject();
        assertEquals(new GateMetadata("remote", null, "Water", null), GateMetadataProtocol.read(partial));
        partial.addProperty("sectorZ", 1.5);
        assertNull(GateMetadataProtocol.read(partial).sector());
        partial.addProperty("sectorZ", -4);
        assertEquals(Map.of("gateId", "id", "sectorX", 3, "sectorZ", -4, "region", "Water"),
                GateMetadataProtocol.payload("id", GateMetadataProtocol.read(partial)));
        var worlds = JsonParser.parseString("""
                {"worlds":[{"serverId":"local","name":"Home","online":true},
                           {"serverId":"remote","name":"West","online":false}]}
                """).getAsJsonObject();
        assertEquals(List.of(new WorldInfo("remote", "West", false)), GateMetadataProtocol.worlds(worlds, "local"));
    }
}
