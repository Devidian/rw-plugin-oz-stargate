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
import net.risingworld.api.events.npc.NpcEnterAreaEvent;
import net.risingworld.api.events.npc.NpcLeaveAreaEvent;
import net.risingworld.api.objects.Area;
import net.risingworld.api.objects.Npc;
import net.risingworld.api.utils.Vector3f;

/** Tracks NPCs within the broad-phase areas of local gate horizons. */
public final class NpcHorizonService {
    private static final String DETECTION_AREA_NAME = "oz.stargate.horizon";

    private record Region(Area area, HorizonZone zone) { }
    private static final class Tracked {
        final Npc npc;
        final HorizonEntryTracker tracker = new HorizonEntryTracker();
        Tracked(Npc npc) { this.npc = npc; }
    }

    private final OZStargate plugin;
    private final LocalGateStore gates;
    private final LocalDialService localDial;
    private final GateNetworkClient network;
    private final Map<Long, Region> regions = new HashMap<>();
    private final Map<Long, Tracked> tracked = new HashMap<>();
    private final Map<Long, Long> arriving = new HashMap<>();
    private List<HorizonZone> zones = List.of();
    private boolean closed;
    private boolean polling;

    public NpcHorizonService(OZStargate plugin, LocalGateStore gates, LocalDialService localDial,
            GateNetworkClient network) {
        this.plugin = plugin;
        this.gates = gates;
        this.localDial = localDial;
        this.network = network;
    }

    public void reload(List<HorizonZone> updated) {
        for (Region region : regions.values()) {
            Server.removeArea(region.area());
            region.area().destroy();
        }
        regions.clear();
        tracked.clear();
        arriving.clear();
        zones = List.copyOf(updated);
        for (HorizonZone zone : zones) {
            Area area = new Area(zone.minX(), zone.minY(), zone.minZ(), zone.maxX(), zone.maxY(), zone.maxZ());
            area.setPriority(Integer.MIN_VALUE);
            // Land Claim ignores this event-only detection area when checking land ownership.
            area.setName(DETECTION_AREA_NAME);
            area.setNameVisible(false);
            Server.addArea(area);
            regions.put(area.getID(), new Region(area, zone));
        }
    }

    public void enter(NpcEnterAreaEvent event) {
        if (closed || !regions.containsKey(event.getArea().getID())) return;
        Npc npc = event.getNpc();
        Tracked current = tracked.computeIfAbsent(npc.getGlobalID(), id -> {
            Tracked entry = new Tracked(npc);
            Vector3f old = event.getOldNpcPosition();
            if (arriving.containsKey(id)) old = npc.getPosition();
            entry.tracker.move(zones, old.x, old.y, old.z);
            return entry;
        });
        examine(current, event.getNewNpcPosition());
        if (!polling && !tracked.isEmpty()) {
            polling = true;
            plugin.executeDelayed(0.1f, this::poll);
        }
    }

    public void leave(NpcLeaveAreaEvent event) {
        if (!regions.containsKey(event.getArea().getID())) return;
        arriving.remove(event.getNpc().getGlobalID(), event.getArea().getID());
        Tracked current = tracked.get(event.getNpc().getGlobalID());
        if (current == null) return;
        Vector3f position = event.getNewNpcPosition();
        current.tracker.move(zones, position.x, position.y, position.z);
        if (regions.values().stream().noneMatch(region -> region.area().isPointInArea(position))) {
            tracked.remove(event.getNpc().getGlobalID(), current);
        }
    }

    private void poll() {
        polling = false;
        if (closed) return;
        for (Tracked entry : List.copyOf(tracked.values())) {
            try {
                if (entry.npc.isDead()) {
                    tracked.remove(entry.npc.getGlobalID(), entry);
                    arriving.remove(entry.npc.getGlobalID());
                } else {
                    examine(entry, entry.npc.getPosition());
                }
            } catch (RuntimeException ex) {
                tracked.remove(entry.npc.getGlobalID(), entry);
                arriving.remove(entry.npc.getGlobalID());
                OZStargate.logger().warn("Cannot track NPC at Stargate horizon: " + ex.getMessage());
            }
        }
        if (!tracked.isEmpty()) {
            polling = true;
            plugin.executeDelayed(0.1f, this::poll);
        }
    }

    private void examine(Tracked entry, Vector3f position) {
        Npc npc = entry.npc;
        String source = entry.tracker.move(zones, position.x, position.y, position.z);
        if (source == null || arriving.containsKey(npc.getGlobalID()) || npc.getRider() != null || npc.isDead()) return;
        GateNetworkClient.GateView view = network.gateView(source);
        if (!view.ready() || !"OPEN".equals(view.state()) || !"OUTGOING".equals(view.direction())) return;
        String target = localDial.openTarget(source);
        if (target == null) return;
        try {
            LocalGateStore.Gate destination = gates.gate(target);
            if (destination == null) return;
            Vector3f arrival = destination.position();
            for (Region region : regions.values()) {
                if (region.zone().gateId().equals(target) && region.area().isPointInArea(arrival)) {
                    arriving.put(npc.getGlobalID(), region.area().getID());
                    break;
                }
            }
            // Establish the destination baseline before teleportation emits any area events.
            entry.tracker.move(zones, arrival.x, arrival.y, arrival.z);
            try {
                npc.setPosition(arrival);
            } catch (RuntimeException ex) {
                arriving.remove(npc.getGlobalID());
                throw ex;
            }
            npc.setRotation(destination.rotation());
        } catch (SQLException | RuntimeException ex) {
            OZStargate.logger().error("NPC Stargate arrival failed: " + ex.getMessage());
        }
    }

    public void close() {
        closed = true;
        reload(List.of());
    }
}
