package de.omegazirkel.risingworld.stargate.horizon;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient;
import de.omegazirkel.risingworld.stargate.network.LocalGateStore;
import de.omegazirkel.risingworld.stargate.sector.LocalDialService;
import net.risingworld.api.Server;
import net.risingworld.api.World;
import net.risingworld.api.events.npc.NpcEnterAreaEvent;
import net.risingworld.api.events.npc.NpcLeaveAreaEvent;
import net.risingworld.api.objects.Area;
import net.risingworld.api.objects.Npc;
import net.risingworld.api.utils.Vector3f;

/** Area events drive local NPC passage. Sampling also catches movement within a rotated gate’s bounds. */
public final class NpcHorizonService {
    private static final float POLL_SECONDS = .1f;
    private static final float APPROACH_MARGIN = 4f;
    private static final long ARRIVAL_GUARD_NANOS = 1_000_000_000L;

    private record Region(HorizonZone zone, Area area, Vector3f center, float radius) {
        static Region of(HorizonZone zone) {
            Vector3f center = new Vector3f((zone.minX() + zone.maxX()) / 2,
                    (zone.minY() + zone.maxY()) / 2, (zone.minZ() + zone.maxZ()) / 2);
            Area area = new Area(zone.minX(), zone.minY(), zone.minZ(), zone.maxX(), zone.maxY(), zone.maxZ());
            // Land Claim recognizes this name and priority as an event-only area.
            area.setName("oz.stargate.horizon");
            area.setPriority(Integer.MIN_VALUE);
            area.setNameVisible(false);
            Server.addArea(area);
            return new Region(zone, area, center, center.distance(zone.maxX(), zone.maxY(), zone.maxZ()) + APPROACH_MARGIN);
        }
    }

    private final OZStargate plugin;
    private final LocalGateStore gates;
    private final LocalDialService localDial;
    private final GateNetworkClient network;
    private final Map<String, Region> regions = new HashMap<>();
    private final Map<Long, Region> byArea = new HashMap<>();
    private final Map<Long, Long> arriving = new HashMap<>();
    private Map<String, Map<Long, Vector3f>> previous = new HashMap<>();
    private boolean closed;

    public NpcHorizonService(OZStargate plugin, LocalGateStore gates, LocalDialService localDial,
            GateNetworkClient network) {
        this.plugin = plugin;
        this.gates = gates;
        this.localDial = localDial;
        this.network = network;
        plugin.executeDelayed(POLL_SECONDS, this::poll);
    }

    public void reload(List<HorizonZone> updated) {
        byArea.clear();
        for (Region region : regions.values()) {
            Server.removeArea(region.area());
            region.area().destroy();
        }
        regions.clear();
        previous.clear();
        for (HorizonZone zone : updated) {
            Region region = Region.of(zone);
            regions.put(zone.gateId(), region);
            byArea.put(region.area().getID(), region);
        }
    }

    public void enter(NpcEnterAreaEvent event) {
        areaMotion(event.getArea(), event.getNpc(), event.getOldNpcPosition(), event.getNewNpcPosition());
    }

    public void leave(NpcLeaveAreaEvent event) {
        // The last segment may have crossed the entire aperture before the next sample.
        areaMotion(event.getArea(), event.getNpc(), event.getOldNpcPosition(), event.getNewNpcPosition());
    }

    private void areaMotion(Area area, Npc npc, Vector3f from, Vector3f to) {
        if (closed || area == null || from == null || to == null) return;
        Region region = byArea.get(area.getID());
        if (region == null || localDial.openTarget(region.zone().gateId()) == null) return;
        try {
            if (!movable(npc)) return;
            OZStargate.logger().debug("NPC horizon area movement " + npc.getGlobalID() + " at " + region.zone().gateId());
            transfer(region.zone(), npc, from, to, System.nanoTime());
        } catch (SQLException | RuntimeException ex) {
            OZStargate.logger().warn("NPC Stargate area passage failed: " + ex.getMessage());
        }
    }

    private boolean movable(Npc npc) {
        return npc != null && !npc.isDead() && !npc.isStatic() && npc.getRider() == null
                && !arriving.containsKey(npc.getGlobalID());
    }

    private void transfer(HorizonZone zone, Npc npc, Vector3f from, Vector3f to, long now) throws SQLException {
        if (!NpcPassage.entered(zone, from, to)) return;
        String source = zone.gateId();
        String target = localDial.openTarget(source);
        if (target == null) return;
        GateNetworkClient.GateView view = network.gateView(source);
        if (!view.ready() || !"OPEN".equals(view.state()) || !"OUTGOING".equals(view.direction())) return;
        LocalGateStore.Gate destination = gates.gate(target);
        if (destination == null || !movable(npc)) return;
        // Reserve before moving. Native setters may synchronously emit leave and enter events.
        arriving.put(npc.getGlobalID(), now + ARRIVAL_GUARD_NANOS);
        OZStargate.logger().debug("Local NPC passage " + npc.getGlobalID() + " from " + source + " to " + target);
        positionNpc(npc, destination);
    }

    private void poll() {
        if (closed) return;
        try {
            long now = System.nanoTime();
            arriving.values().removeIf(until -> now >= until);
            Map<String, Map<Long, Vector3f>> current = new HashMap<>();
            for (String source : localDial.openSources()) {
                Region region = regions.get(source);
                if (region == null) continue;
                GateNetworkClient.GateView view = network.gateView(source);
                if (!view.ready() || !"OPEN".equals(view.state()) || !"OUTGOING".equals(view.direction())) continue;
                Map<Long, Vector3f> samples = new HashMap<>();
                current.put(source, samples);
                sample(region, previous.getOrDefault(source, Map.of()), samples, now);
            }
            previous = current;
        } finally {
            if (!closed) plugin.executeDelayed(POLL_SECONDS, this::poll);
        }
    }

    private void sample(Region region, Map<Long, Vector3f> prior, Map<Long, Vector3f> samples, long now) {
        try {
            for (Npc npc : World.getAllNpcsInRange(region.center(), region.radius())) {
                try {
                    if (!movable(npc)) continue;
                    long id = npc.getGlobalID();
                    Vector3f position = npc.getPosition();
                    if (samples.putIfAbsent(id, position) != null) continue;
                    Vector3f old = prior.get(id);
                    if (old != null) transfer(region.zone(), npc, old, position, now);
                    if (arriving.containsKey(id)) samples.remove(id);
                } catch (SQLException | RuntimeException ex) {
                    OZStargate.logger().warn("NPC Stargate arrival failed: " + ex.getMessage());
                }
            }
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("Cannot sample NPCs at Stargate horizon: " + ex.getMessage());
        }
    }

    private static void positionNpc(Npc npc, LocalGateStore.Gate destination) {
        npc.setPosition(destination.position());
        // The API returns void. Leave the original rotation intact if the move was rejected.
        if (npc.getPosition().distanceSquared(destination.position()) > 1f) {
            OZStargate.logger().warn("NPC Stargate arrival could not be confirmed for " + npc.getGlobalID());
            return;
        }
        npc.setRotation(destination.rotation());
    }

    public void close() {
        closed = true;
        reload(List.of());
        arriving.clear();
    }
}
