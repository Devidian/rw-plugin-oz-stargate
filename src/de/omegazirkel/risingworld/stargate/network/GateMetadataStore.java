package de.omegazirkel.risingworld.stargate.network;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.omegazirkel.risingworld.stargate.network.GateNetworkClient.GateMetadata;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient.WorldInfo;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;

/** Gate-owned environment data and a network-scoped cache shared across players. */
final class GateMetadataStore {
    private final Connection database;

    GateMetadataStore(Connection database) { this.database = database; }

    void initialize() throws SQLException {
        try (Statement statement = database.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS stargate_gate_metadata (
                        gate_id TEXT PRIMARY KEY, region TEXT, biome TEXT)
                    """);
            statement.executeUpdate("""
                    CREATE TRIGGER IF NOT EXISTS stargate_gate_metadata_delete AFTER DELETE ON stargates
                    BEGIN DELETE FROM stargate_gate_metadata WHERE gate_id=OLD.gate_id; END
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS stargate_network_worlds (
                        network_code TEXT NOT NULL, server_id TEXT NOT NULL, name TEXT NOT NULL,
                        PRIMARY KEY(network_code, server_id))
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS stargate_network_gate_metadata (
                        network_code TEXT NOT NULL, gate_id TEXT NOT NULL, server_id TEXT NOT NULL,
                        sector_x INTEGER, sector_z INTEGER, region TEXT, biome TEXT,
                        PRIMARY KEY(network_code, gate_id))
                    """);
            statement.executeUpdate("""
                    CREATE TRIGGER IF NOT EXISTS stargate_network_world_delete AFTER DELETE ON stargate_network_worlds
                    BEGIN DELETE FROM stargate_network_gate_metadata
                        WHERE network_code=OLD.network_code AND server_id=OLD.server_id; END
                    """);
        }
    }

    GateMetadata local(String id) throws SQLException {
        try (PreparedStatement query = database.prepareStatement("""
                SELECT s.sector_x, s.sector_z, m.region, m.biome
                FROM stargates g LEFT JOIN stargate_local_sectors s ON s.gate_id=g.gate_id
                LEFT JOIN stargate_gate_metadata m ON m.gate_id=g.gate_id WHERE g.gate_id=?
                """)) {
            query.setString(1, id);
            try (ResultSet row = query.executeQuery()) {
                return row.next() ? read(row, "") : null;
            }
        }
    }

    boolean updateLocal(String id, String region, String biome) throws SQLException {
        if (region == null && biome == null) return false;
        try (PreparedStatement update = database.prepareStatement("""
                INSERT INTO stargate_gate_metadata(gate_id,region,biome)
                SELECT gate_id,?,? FROM stargates WHERE gate_id=?
                ON CONFLICT(gate_id) DO UPDATE SET
                    region=COALESCE(excluded.region,region), biome=COALESCE(excluded.biome,biome)
                WHERE (excluded.region IS NOT NULL AND excluded.region IS NOT region)
                    OR (excluded.biome IS NOT NULL AND excluded.biome IS NOT biome)
                """)) {
            update.setString(1, region);
            update.setString(2, biome);
            update.setString(3, id);
            return update.executeUpdate() == 1;
        }
    }

    GateMetadata remote(String code, String id) throws SQLException {
        try (PreparedStatement query = database.prepareStatement("""
                SELECT server_id, sector_x, sector_z, region, biome FROM stargate_network_gate_metadata
                WHERE network_code=? AND gate_id=?
                """)) {
            query.setString(1, code);
            query.setString(2, id);
            try (ResultSet row = query.executeQuery()) {
                return row.next() ? read(row, row.getString("server_id")) : null;
            }
        }
    }

    private static GateMetadata read(ResultSet row, String server) throws SQLException {
        SectorAddress sector = row.getObject("sector_x") == null || row.getObject("sector_z") == null
                ? null : new SectorAddress(row.getInt("sector_x"), row.getInt("sector_z"));
        return new GateMetadata(server, sector, row.getString("region"), row.getString("biome"));
    }

    void updateRemote(String code, String id, GateMetadata data) throws SQLException {
        GateMetadata prior = remote(code, id);
        if (prior != null && prior.serverId().equals(data.serverId())) {
            data = new GateMetadata(data.serverId(), data.sector() == null ? prior.sector() : data.sector(),
                    data.region() == null ? prior.region() : data.region(),
                    data.biome() == null ? prior.biome() : data.biome());
        }
        if (data.equals(prior)) return;
        try (PreparedStatement update = database.prepareStatement("""
                INSERT INTO stargate_network_gate_metadata VALUES (?,?,?,?,?,?,?)
                ON CONFLICT(network_code,gate_id) DO UPDATE SET server_id=excluded.server_id,
                    sector_x=excluded.sector_x, sector_z=excluded.sector_z,
                    region=excluded.region, biome=excluded.biome
                """)) {
            update.setString(1, code);
            update.setString(2, id);
            update.setString(3, data.serverId());
            update.setObject(4, data.sector() == null ? null : data.sector().x());
            update.setObject(5, data.sector() == null ? null : data.sector().z());
            update.setString(6, data.region());
            update.setString(7, data.biome());
            update.executeUpdate();
        }
    }

    void removeRemote(String code, String id) throws SQLException {
        try (PreparedStatement delete = database.prepareStatement(
                "DELETE FROM stargate_network_gate_metadata WHERE network_code=? AND gate_id=?")) {
            delete.setString(1, code);
            delete.setString(2, id);
            delete.executeUpdate();
        }
    }

    List<WorldInfo> worlds(String code) throws SQLException {
        List<WorldInfo> result = new ArrayList<>();
        try (PreparedStatement query = database.prepareStatement("""
                SELECT server_id,name FROM stargate_network_worlds WHERE network_code=? ORDER BY name,server_id
                """)) {
            query.setString(1, code);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) result.add(new WorldInfo(rows.getString(1), rows.getString(2), false));
            }
        }
        return List.copyOf(result);
    }

    /** A complete relay snapshot includes disconnected members. Removed members lose visibility. */
    void updateWorlds(String code, List<WorldInfo> current) throws SQLException {
        Set<String> obsolete = new HashSet<>();
        for (WorldInfo old : worlds(code)) obsolete.add(old.serverId());
        try (PreparedStatement update = database.prepareStatement("""
                INSERT INTO stargate_network_worlds VALUES (?,?,?)
                ON CONFLICT(network_code,server_id) DO UPDATE SET name=excluded.name WHERE name IS NOT excluded.name
                """)) {
            for (WorldInfo world : current) {
                obsolete.remove(world.serverId());
                update.setString(1, code);
                update.setString(2, world.serverId());
                update.setString(3, world.name());
                update.executeUpdate();
            }
        }
        try (PreparedStatement delete = database.prepareStatement(
                "DELETE FROM stargate_network_worlds WHERE network_code=? AND server_id=?")) {
            for (String id : obsolete) {
                delete.setString(1, code);
                delete.setString(2, id);
                delete.executeUpdate();
            }
        }
    }
}
