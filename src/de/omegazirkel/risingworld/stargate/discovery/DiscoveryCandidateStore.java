package de.omegazirkel.risingworld.stargate.discovery;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.omegazirkel.risingworld.stargate.sector.SectorAddress;

/** Persisted, per-source pool of remote sectors and suitable chunks. */
public final class DiscoveryCandidateStore {
    public record Chunk(int x, int z) { }
    private record Site(SectorAddress sector, Chunk chunk) { }
    private final Connection database;

    public DiscoveryCandidateStore(Connection database) { this.database = database; }

    public synchronized void initialize() throws SQLException {
        try (Statement statement = database.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS stargate_discovery_candidates "
                    + "(source_gate_id TEXT NOT NULL, radius INTEGER NOT NULL, sector_x INTEGER NOT NULL, "
                    + "sector_z INTEGER NOT NULL, chunk_x INTEGER NOT NULL, chunk_z INTEGER NOT NULL, "
                    + "PRIMARY KEY(source_gate_id,chunk_x,chunk_z))");
            statement.executeUpdate("CREATE INDEX IF NOT EXISTS stargate_discovery_candidates_sector "
                    + "ON stargate_discovery_candidates(source_gate_id,sector_x,sector_z)");
            statement.executeUpdate("CREATE TRIGGER IF NOT EXISTS stargate_discovery_source_deleted "
                    + "AFTER DELETE ON stargates BEGIN DELETE FROM stargate_discovery_candidates "
                    + "WHERE source_gate_id=OLD.gate_id; END");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS stargate_discovery_scan_progress "
                    + "(sector_x INTEGER NOT NULL, sector_z INTEGER NOT NULL, next_probe INTEGER NOT NULL, "
                    + "candidate_x INTEGER, candidate_z INTEGER, "
                    + "PRIMARY KEY(sector_x,sector_z))");
            statement.executeUpdate("CREATE TRIGGER IF NOT EXISTS stargate_discovery_sector_occupied "
                    + "AFTER INSERT ON stargate_local_sectors BEGIN DELETE FROM stargate_discovery_scan_progress "
                    + "WHERE sector_x=NEW.sector_x AND sector_z=NEW.sector_z; END");
        }
    }

    public synchronized boolean prune(String sourceId, int radius) throws SQLException {
        int removed;
        try (PreparedStatement statement = database.prepareStatement(
                "DELETE FROM stargate_discovery_candidates WHERE source_gate_id=? AND radius<>?")) {
            statement.setString(1, sourceId); statement.setInt(2, radius); removed = statement.executeUpdate();
        }
        try (Statement statement = database.createStatement()) {
            removed += statement.executeUpdate("DELETE FROM stargate_discovery_candidates WHERE EXISTS "
                    + "(SELECT 1 FROM stargate_local_sectors s WHERE "
                    + "s.sector_x=stargate_discovery_candidates.sector_x "
                    + "AND s.sector_z=stargate_discovery_candidates.sector_z)");
        }
        return removed > 0;
    }

    synchronized boolean hasAvailable(String sourceId, int radius, int maxSector) throws SQLException {
        try (PreparedStatement statement = database.prepareStatement(
                "SELECT 1 FROM stargate_discovery_candidates c WHERE c.source_gate_id=? AND c.radius=? "
                + "AND NOT EXISTS (SELECT 1 FROM stargate_local_sectors origin WHERE origin.gate_id=c.source_gate_id "
                + "AND (abs(origin.sector_x-c.sector_x)>c.radius OR abs(origin.sector_z-c.sector_z)>c.radius)) "
                + "AND (?3 < 0 OR (c.sector_x BETWEEN -?3 AND ?3 AND c.sector_z BETWEEN -?3 AND ?3)) "
                + "AND NOT EXISTS (SELECT 1 FROM stargate_local_sectors s "
                + "WHERE s.sector_x=c.sector_x AND s.sector_z=c.sector_z) LIMIT 1")) {
            statement.setString(1, sourceId);
            statement.setInt(2, radius);
            statement.setInt(3, maxSector);
            try (ResultSet rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    synchronized Map<SectorAddress, Integer> progress(SectorAddress origin, int radius) throws SQLException {
        Map<SectorAddress, Integer> result = new HashMap<>();
        try (PreparedStatement statement = database.prepareStatement(
                "SELECT sector_x,sector_z,next_probe FROM stargate_discovery_scan_progress "
                + "WHERE sector_x BETWEEN ? AND ? AND sector_z BETWEEN ? AND ?")) {
            statement.setInt(1, origin.x() - radius);
            statement.setInt(2, origin.x() + radius);
            statement.setInt(3, origin.z() - radius);
            statement.setInt(4, origin.z() + radius);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.put(new SectorAddress(rows.getInt(1), rows.getInt(2)), rows.getInt(3));
            }
        }
        return result;
    }

    synchronized void recordProbe(SectorAddress sector, int nextProbe, Chunk candidate) throws SQLException {
        try (PreparedStatement statement = database.prepareStatement(
                "INSERT INTO stargate_discovery_scan_progress(sector_x,sector_z,next_probe,candidate_x,candidate_z) "
                + "VALUES(?,?,?,?,?) ON CONFLICT(sector_x,sector_z) DO UPDATE SET next_probe=excluded.next_probe, "
                + "candidate_x=excluded.candidate_x,candidate_z=excluded.candidate_z")) {
            statement.setInt(1, sector.x());
            statement.setInt(2, sector.z());
            statement.setInt(3, nextProbe);
            if (candidate == null) {
                statement.setNull(4, java.sql.Types.INTEGER);
                statement.setNull(5, java.sql.Types.INTEGER);
            } else {
                statement.setInt(4, candidate.x());
                statement.setInt(5, candidate.z());
            }
            statement.executeUpdate();
        }
    }

    public synchronized List<SectorAddress> sectors(String sourceId) throws SQLException {
        List<SectorAddress> result = new ArrayList<>();
        try (PreparedStatement statement = database.prepareStatement(
                "SELECT DISTINCT sector_x,sector_z FROM stargate_discovery_candidates "
                        + "WHERE source_gate_id=? ORDER BY sector_x,sector_z")) {
            statement.setString(1, sourceId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(new SectorAddress(rows.getInt(1), rows.getInt(2)));
            }
        }
        return List.copyOf(result);
    }

    public synchronized List<Chunk> chunks(String sourceId, SectorAddress sector) throws SQLException {
        List<Chunk> result = new ArrayList<>();
        try (PreparedStatement statement = database.prepareStatement(
                "SELECT chunk_x,chunk_z FROM stargate_discovery_candidates "
                        + "WHERE source_gate_id=? AND sector_x=? AND sector_z=? ORDER BY chunk_x,chunk_z")) {
            statement.setString(1, sourceId);
            statement.setInt(2, sector.x()); statement.setInt(3, sector.z());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(new Chunk(rows.getInt(1), rows.getInt(2)));
            }
        }
        return List.copyOf(result);
    }

    public synchronized void add(String sourceId, int radius, SectorAddress sector, Chunk chunk) throws SQLException {
        try (PreparedStatement statement = database.prepareStatement(
                "INSERT OR IGNORE INTO stargate_discovery_candidates "
                        + "(source_gate_id,radius,sector_x,sector_z,chunk_x,chunk_z) VALUES(?,?,?,?,?,?)")) {
            statement.setString(1, sourceId); statement.setInt(2, radius);
            statement.setInt(3, sector.x()); statement.setInt(4, sector.z());
            statement.setInt(5, chunk.x()); statement.setInt(6, chunk.z()); statement.executeUpdate();
        }
    }

    public synchronized void removeSector(SectorAddress sector) throws SQLException {
        try (PreparedStatement statement = database.prepareStatement(
                "DELETE FROM stargate_discovery_candidates WHERE sector_x=? AND sector_z=?")) {
            statement.setInt(1, sector.x()); statement.setInt(2, sector.z()); statement.executeUpdate();
        }
    }

    public synchronized void removeChunk(Chunk chunk) throws SQLException {
        if (!database.getAutoCommit()) throw new SQLException("Unexpected nested discovery invalidation");
        database.setAutoCommit(false);
        try (PreparedStatement clear = database.prepareStatement(
                    "UPDATE stargate_discovery_scan_progress SET candidate_x=NULL,candidate_z=NULL "
                    + "WHERE sector_x=? AND sector_z=? AND candidate_x=? AND candidate_z=?");
                PreparedStatement delete = database.prepareStatement(
                    "DELETE FROM stargate_discovery_candidates WHERE chunk_x=? AND chunk_z=?")) {
            SectorAddress sector = SectorAddress.fromChunk(chunk.x(), chunk.z());
            clear.setInt(1, sector.x()); clear.setInt(2, sector.z());
            clear.setInt(3, chunk.x()); clear.setInt(4, chunk.z()); clear.executeUpdate();
            delete.setInt(1, chunk.x()); delete.setInt(2, chunk.z()); delete.executeUpdate();
            database.commit();
        } catch (SQLException | RuntimeException ex) {
            database.rollback();
            throw ex;
        } finally { database.setAutoCommit(true); }
    }

    /** Reuse validated sites in other gate pools without exceeding the per-source limits. */
    public synchronized void copyKnown(String sourceId, SectorAddress origin, int radius,
            int maxSectors, int maxChunksPerSector) throws SQLException {
        copyKnown(sourceId, origin, radius, maxSectors, maxChunksPerSector, -1);
    }

    synchronized void copyKnown(String sourceId, SectorAddress origin, int radius,
            int maxSectors, int maxChunksPerSector, int maxSector) throws SQLException {
        var area = new DiscoveryArea(origin, radius, maxSector);
        Set<SectorAddress> known = new HashSet<>(sectors(sourceId));
        known.removeIf(sector -> !area.canSearch(sector));
        if (known.size() >= maxSectors) return;
        List<Site> sites = new ArrayList<>();
        try (PreparedStatement statement = database.prepareStatement(
                "SELECT c.sector_x,c.sector_z,c.chunk_x,c.chunk_z FROM "
                        + "(SELECT sector_x,sector_z,chunk_x,chunk_z FROM stargate_discovery_candidates "
                        + "UNION SELECT sector_x,sector_z,candidate_x,candidate_z "
                        + "FROM stargate_discovery_scan_progress WHERE candidate_x IS NOT NULL) c WHERE NOT EXISTS "
                        + "(SELECT 1 FROM stargate_local_sectors s WHERE "
                        + "s.sector_x=c.sector_x AND s.sector_z=c.sector_z)")) {
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    SectorAddress sector = new SectorAddress(rows.getInt(1), rows.getInt(2));
                    if (area.canSearch(sector))
                        sites.add(new Site(sector, new Chunk(rows.getInt(3), rows.getInt(4))));
                }
            }
        }
        sites.sort(Comparator.comparingLong(site -> {
            long dx = (long) site.sector().x() - origin.x();
            long dz = (long) site.sector().z() - origin.z();
            return dx * dx + dz * dz;
        }));
        Map<SectorAddress, Integer> counts = new HashMap<>();
        for (Site site : sites) {
            SectorAddress sector = site.sector();
            if (!known.contains(sector) && known.size() >= maxSectors) continue;
            Integer count = counts.get(sector);
            if (count == null) count = chunks(sourceId, sector).size();
            if (count >= maxChunksPerSector) continue;
            add(sourceId, radius, sector, site.chunk());
            known.add(sector);
            counts.put(sector, count + 1);
        }
    }
}
