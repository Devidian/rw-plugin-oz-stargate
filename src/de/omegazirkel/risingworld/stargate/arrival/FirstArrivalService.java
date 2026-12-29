package de.omegazirkel.risingworld.stargate.arrival;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.stargate.PluginSettings;
import de.omegazirkel.risingworld.stargate.audio.GateAudioTiming;
import de.omegazirkel.risingworld.stargate.horizon.HorizonService;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient;
import de.omegazirkel.risingworld.stargate.network.LocalGateStore;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;
import de.omegazirkel.risingworld.stargate.transfer.TransferService;
import de.omegazirkel.risingworld.stargate.ui.StargatePlayerPluginSettings;
import de.omegazirkel.risingworld.stargate.ui.TravelScreenService;
import de.omegazirkel.risingworld.stargate.visual.GateVisualService;
import net.risingworld.api.events.player.PlayerConnectEvent;
import net.risingworld.api.objects.Player;
import net.risingworld.api.utils.SpawnPointType;

/** Only a new native character may acquire an initial gate spawn. */
public final class FirstArrivalService {
    private static final float STEP_SECONDS = GateAudioTiming.INCOMING_CHEVRON_MS / 1000f;
    private static final float OPEN_SECONDS = 10f;

    private record Arrival(String uid, Player player, String gateId, boolean wasInvisible, boolean artificial) { }
    private final OZStargate plugin;
    private final PluginSettings settings;
    private final FirstArrivalStore store;
    private final LocalGateStore gates;
    private final GateNetworkClient network;
    private final TransferService transfers;
    private final HorizonService horizons;
    private final GateVisualService visuals;
    private final TravelScreenService travelScreen;
    private record Candidate(Player player, String gateId, boolean wasInvisible) { }
    private final Map<String, Candidate> candidates = new HashMap<>();
    private final Map<String, Arrival> active = new HashMap<>();
    private final Map<String, GateNetworkClient.GateView> reserved = new HashMap<>();
    private boolean closed;

    public FirstArrivalService(OZStargate plugin, PluginSettings settings, FirstArrivalStore store, LocalGateStore gates,
            GateNetworkClient network, TransferService transfers, HorizonService horizons, GateVisualService visuals,
            TravelScreenService travelScreen) {
        this.plugin = plugin;
        this.settings = settings;
        this.store = store;
        this.gates = gates;
        this.network = network;
        this.transfers = transfers;
        this.horizons = horizons;
        this.visuals = visuals;
        this.travelScreen = travelScreen;
        network.setArtificialArrival(reserved::get, reserved::containsKey);
    }

    public void connect(PlayerConnectEvent event) {
        if (closed) return;
        Player player = event.getPlayer();
        String uid = player.getUID();
        try {
            FirstArrivalStore.Visit visit = store.visit(uid);
            String incomingId = transfers.incomingId(uid);
            if (incomingId != null) {
                if (visit == null && event.isNewPlayer()) store.pendingTransfer(uid, incomingId);
                return;
            }
            if (visit != null && "DONE".equals(visit.state())) return;
            if (!event.isNewPlayer()) {
                // Interrupted animation or legacy transfer. Never reroll a resident's destination.
                if (visit != null && "ARRIVING".equals(visit.state())) player.setInvisible(visit.wasInvisible());
                store.done(uid);
                return;
            }
            if (!settings.spawnNewPlayersAtStargates) return;
            String gateId = selectGate();
            LocalGateStore.Gate gate = gateId == null ? null : gates.gate(gateId);
            if (gate == null) {
                store.done(uid);
                return;
            }
            store.arm(uid, player.isInvisible());
            candidates.put(uid, new Candidate(player, gateId, player.isInvisible()));
            try {
                setDefault(player, gate);
            } catch (RuntimeException ex) {
                OZStargate.logger().warn("Deferring initial default spawn until spawn event: " + ex.getMessage());
            }
            travelScreen.showLoading(player, StargatePlayerPluginSettings.travelScreenMode(player));
            player.setPosition(gate.position());
            player.setRotation(gate.rotation());
        } catch (SQLException | RuntimeException ex) {
            OZStargate.logger().error("Cannot prepare first Stargate visit: " + ex.getMessage());
        }
    }

    private static void setDefault(Player player, LocalGateStore.Gate gate) {
        var exit = gate.position();
        player.setSpawnPoint(SpawnPointType.Default, (double) exit.x, exit.y, exit.z, gate.rotation(), "");
    }

    /** Called after claim and inventory application, before the transfer's native save. */
    public void transferred(Player player, String transferId, LocalGateStore.Gate gate) {
        try {
            var visit = store.visit(player.getUID());
            if (visit == null || !visit.awaiting(transferId)) return;
            setDefault(player, gate);
            store.done(player.getUID());
        } catch (SQLException | RuntimeException ex) {
            OZStargate.logger().error("Cannot initialize incoming default spawn: " + ex.getMessage());
        }
    }

    private String selectGate() throws SQLException {
        List<String> free = new ArrayList<>(), incoming = new ArrayList<>();
        List<String> fallbackFree = new ArrayList<>(), fallbackIncoming = new ArrayList<>();
        for (String gateId : gates.ids()) {
            var gate = gates.gate(gateId);
            if (!visuals.hasPlacement(gateId) || gate == null
                    || !SectorAddress.fromWorld(gate.position()).isAccessible()) continue;
            GateNetworkClient.GateView view = network.gateView(gateId);
            boolean eligible = settings.randomFirstArrival || gates.isStartGate(gateId);
            if (network.isIdleForArtificialArrival(gateId) && !network.hasPendingUnregister(gateId)) {
                if (eligible) free.add(gateId);
                else if (gates.isOriginGate(gateId)) fallbackFree.add(gateId);
            } else if ("OPEN".equals(view.state()) && "INCOMING".equals(view.direction())) {
                if (eligible) incoming.add(gateId);
                else if (gates.isOriginGate(gateId)) fallbackIncoming.add(gateId);
            }
        }
        return chooseGate(free, incoming, fallbackFree, fallbackIncoming);
    }

    static String chooseGate(List<String> free, List<String> incoming, List<String> originFree,
            List<String> originIncoming) {
        for (var choices : List.of(free, incoming, originFree, originIncoming)) {
            if (!choices.isEmpty()) return choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
        }
        return null;
    }

    public void spawn(Player player) {
        if (closed) return;
        String uid = player.getUID();
        Candidate candidate = candidates.remove(uid);
        if (candidate == null || candidate.player() != player) return;
        try {
            if (transfers.incomingId(uid) != null) return;
            String id = candidate.gateId();
            var gate = gates.gate(id);
            if (gate == null || !visuals.hasPlacement(id)
                    || !SectorAddress.fromWorld(gate.position()).isAccessible()) {
                store.done(uid);
                return;
            }
            var exit = gate.position();
            if (player.getPosition64().distanceSquared(exit.x, exit.y, exit.z) > 0.01) {
                OZStargate.logger().warn("Initial gate position not retained at spawn, applying fallback");
                player.setPosition(exit);
            }
            player.setRotation(gate.rotation());
            var current = player.getSpawnPosition64(SpawnPointType.Default);
            if (current == null || current.distanceSquared(exit.x, exit.y, exit.z) > 0.0001)
                setDefault(player, gate);
            horizons.reset(player);
            // Gate state can change while the native client loads. Never take over a busy gate.
            boolean artificial = network.isIdleForArtificialArrival(id) && !network.hasPendingUnregister(id);
            var view = network.gateView(id);
            if (!artificial && !("OPEN".equals(view.state()) && "INCOMING".equals(view.direction()))) {
                store.done(uid);
                return;
            }
            player.setInvisible(true);
            start(new Arrival(uid, player, id, candidate.wasInvisible(), artificial));
        } catch (SQLException | RuntimeException ex) {
            Arrival arrival = active.get(uid);
            if (arrival != null) abort(arrival);
            else player.setInvisible(candidate.wasInvisible());
            OZStargate.logger().error("Cannot start first Stargate arrival: " + ex.getMessage());
        }
    }

    private void start(Arrival arrival) throws SQLException {
        active.put(arrival.uid(), arrival);
        if (arrival.artificial()) {
            step(arrival, 1);
        } else {
            announce(arrival);
            plugin.executeDelayed(OPEN_SECONDS, () -> finish(arrival));
        }
    }

    private void step(Arrival arrival, int chevrons) {
        if (active.get(arrival.uid()) != arrival) return;
        long now = System.nanoTime();
        reserved.put(arrival.gateId(), new GateNetworkClient.GateView("INCOMING", "INCOMING", "",
                chevrons, true, GateAudioTiming.INCOMING_CHEVRON_MS, now));
        network.refreshViews();
        if (chevrons < 7) plugin.executeDelayed(STEP_SECONDS, () -> step(arrival, chevrons + 1));
        else plugin.executeDelayed(STEP_SECONDS, () -> open(arrival));
    }

    private void open(Arrival arrival) {
        if (active.get(arrival.uid()) != arrival) return;
        long now = System.nanoTime();
        reserved.put(arrival.gateId(), new GateNetworkClient.GateView("OPEN", "INCOMING", "", 7,
                true, GateAudioTiming.INCOMING_CHEVRON_MS, now, now));
        network.refreshViews();
        try { announce(arrival); }
        catch (SQLException | RuntimeException ex) {
            abort(arrival);
            OZStargate.logger().error("First Stargate arrival gate disappeared: " + ex.getMessage());
            return;
        }
        plugin.executeDelayed(OPEN_SECONDS, () -> finish(arrival));
    }

    private void announce(Arrival arrival) throws SQLException {
        LocalGateStore.Gate gate = gates.gate(arrival.gateId());
        if (gate == null) throw new SQLException("Arrival gate removed: " + arrival.gateId());
        visuals.arrived(arrival.player(), arrival.gateId());
    }

    private void finish(Arrival arrival) {
        if (active.get(arrival.uid()) != arrival) return;
        active.remove(arrival.uid());
        if (arrival.artificial()) {
            reserved.remove(arrival.gateId());
            network.refreshViews();
        }
        try { store.done(arrival.uid()); }
        catch (SQLException ex) {
            OZStargate.logger().error("Cannot finish first Stargate visit: " + ex.getMessage());
        }
        if (arrival.player().isConnected()) {
            arrival.player().setInvisible(arrival.wasInvisible());
            visuals.arrivedPlayer(arrival.player(), arrival.gateId());
        }
    }

    private void abort(Arrival arrival) {
        if (active.remove(arrival.uid(), arrival) && arrival.artificial()) {
            reserved.remove(arrival.gateId());
            network.refreshViews();
        }
        if (arrival.player().isConnected()) travelScreen.remove(arrival.player());
        if (arrival.player().isConnected()) arrival.player().setInvisible(arrival.wasInvisible());
    }

    public void disconnect(Player player) {
        String uid = player.getUID();
        candidates.remove(uid);
        Arrival arrival = active.get(uid);
        if (arrival != null) abort(arrival);
    }

    public boolean inProgress(String uid) { return candidates.containsKey(uid) || active.containsKey(uid); }

    public void close() {
        closed = true;
        for (Arrival arrival : List.copyOf(active.values())) abort(arrival);
        for (Candidate candidate : candidates.values()) {
            if (candidate.player().isConnected()) {
                travelScreen.remove(candidate.player());
                candidate.player().setInvisible(candidate.wasInvisible());
            }
        }
        candidates.clear();
        reserved.clear();
        network.refreshViews();
    }
}
