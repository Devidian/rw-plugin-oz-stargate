package de.omegazirkel.risingworld.stargate.addressbook;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.stargate.PluginSettings;
import de.omegazirkel.risingworld.stargate.dhd.DhdModelPlacement;
import de.omegazirkel.risingworld.stargate.dhd.DhdModelStore;
import de.omegazirkel.risingworld.stargate.dhd.DhdStore;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient;
import de.omegazirkel.risingworld.stargate.network.LocalGateStore;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;
import de.omegazirkel.risingworld.stargate.visual.GateVisualStore;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.bridge.FactionBridge;
import net.risingworld.api.Server;
import net.risingworld.api.World;
import net.risingworld.api.objects.Player;
import net.risingworld.api.objects.world.ObjectElement;
import net.risingworld.api.utils.Utils.ChunkUtils;
import net.risingworld.api.utils.Vector3i;

/** Discovers active consoles on chunk entry and synchronizes each player's cache. */
public final class AddressBookService implements AutoCloseable {
    private static final String UNASSIGNED = "UNASSIGNED";
    private final OZStargate plugin;
    private final PluginSettings settings;
    private final I18n i18n;
    private final AddressBookStore store;
    private final DhdStore objects;
    private final DhdModelStore models;
    private final GateVisualStore visuals;
    private final LocalGateStore gates;
    private final GateNetworkClient network;
    private final FactionBridge factions;
    private final Map<String, Vector3i> lastChunks = new HashMap<>();
    private final Map<String, String> lastCodes = new HashMap<>();
    private final Map<String, Long> metadataRetries = new HashMap<>();
    private final Set<String> syncing = new HashSet<>();
    private final Map<String, List<Consumer<Boolean>>> syncWaiters = new HashMap<>();
    private Consumer<Player> factionCheck = player -> { };
    private Runnable changed = () -> { };
    private Predicate<String> discoveryAllowed = uid -> true;
    private boolean closed;
    private final Map<String, String> entryAddresses = new HashMap<>();

    public AddressBookService(OZStargate plugin, PluginSettings settings, I18n i18n,
            AddressBookStore store, DhdStore objects, DhdModelStore models, LocalGateStore gates,
            GateNetworkClient network, GateVisualStore visuals) {
        this.plugin = plugin; this.settings = settings; this.i18n = i18n; this.store = store;
        this.objects = objects; this.models = models; this.gates = gates; this.network = network;
        this.visuals = visuals;
        this.factions = new FactionBridge(plugin);
    }

    public void setFactionCheck(Consumer<Player> check) { factionCheck = check; }
    public void setChanged(Runnable observer) { changed = observer; }
    public void setDiscoveryAllowed(Predicate<String> allowed) { discoveryAllowed = allowed; }
    public void start() { plugin.executeDelayed(1f, this::tick); }

    private String code() {
        if (!settings.networkEnabled) return "LOCAL";
        if (network.networkCode() != null) return network.networkCode();
        return settings.networkCodeTrusted == null || settings.networkCodeTrusted.isBlank()
                ? UNASSIGNED : settings.networkCodeTrusted;
    }

    public List<String> known(Player player) {
        String code = code();
        if (player == null || code == null || code.isBlank()) return List.of();
        try {
            List<String> local = store.knownLocal(player.getUID());
            if (!settings.networkEnabled || !de.omegazirkel.risingworld.tools.ExternalDataConsent.isGranted(player,
                    de.omegazirkel.risingworld.tools.ExternalDataConsent.Purpose.STARGATE)) return local;
            return java.util.stream.Stream.concat(java.util.stream.Stream.concat(local.stream(),
                    store.known(code, player.getUID()).stream()), entryAddresses.keySet().stream())
                    .distinct().sorted().toList();
        }
        catch (SQLException ex) { error(ex); return List.of(); }
    }

    public List<String> knownAddresses(Player player) {
        try {
            String code = code();
            List<String> addresses = new ArrayList<>();
            for (String gateId : known(player)) {
                String address = gates.exists(gateId) ? gates.localAddress(gateId) : store.address(code, gateId);
                addresses.add(address == null ? gateId : address);
            }
            return addresses.stream().distinct().sorted().toList();
        } catch (SQLException ex) { error(ex); return List.of(); }
    }

    /** Relay entries are transient visibility and never become player discoveries. */
    public void setEntryGates(Map<String, String> entries) {
        entryAddresses.clear();
        entryAddresses.putAll(entries);
        changed.run();
    }

    public boolean isEntryAddress(String address) {
        if (entryAddresses.containsKey(address) || entryAddresses.containsValue(address)) return true;
        try {
            String id = gates.gateByAddress(address);
            return id != null && id.equals(gates.entryGate());
        } catch (SQLException ex) { error(ex); return false; }
    }

    public void setGateDetails(String gateId, String address, String localAddress, String alias) {
        try { store.setGateDetails(code(), gateId, address, localAddress, alias); }
        catch (SQLException ex) { error(ex); }
    }

    public String localByAddress(String address) {
        try { return store.localByAddress(code(), address); }
        catch (SQLException ex) { error(ex); return null; }
    }

    public String aliasByAddress(String address) {
        try { return store.aliasByAddress(code(), address); }
        catch (SQLException ex) { error(ex); return null; }
    }

    public String aliasByGateId(String gateId) {
        try { return store.alias(code(), gateId); }
        catch (SQLException ex) { error(ex); return null; }
    }

    public boolean migrateLocalGates(String fromCode, String toCode) {
        try { store.migrateLocalGates(fromCode, toCode, gates.ids()); changed.run(); return true; }
        catch (SQLException ex) { error(ex); return false; }
    }

    private String gateId(String address) throws SQLException {
        String local = gates.gateByAddress(address);
        return local == null ? store.gateIdByAddress(code(), address) : local;
    }

    /** Address-book membership is checked independently of the shared network gate cache. */
    public String visibleRemoteId(Player player, String address, Set<String> authorizedShares) throws SQLException {
        String id = store.gateIdByAddress(code(), address);
        if (id == null) id = address;
        return authorizedShares.contains(address) || entryAddresses.containsKey(id)
                || store.knows(code(), player.getUID(), id) ? id : null;
    }

    public String personalName(Player player, String address) {
        if (player == null || !knownAddresses(player).contains(address)) return null;
        try { String id = gateId(address); return id == null ? null : store.personalName(player.getUID(), id); }
        catch (SQLException ex) { error(ex); return null; }
    }

    public void setPersonalName(Player player, String address, String name) {
        if (player == null || !knownAddresses(player).contains(address)) return;
        try { String id = gateId(address); if (id != null) { store.setPersonalName(player.getUID(), id, name.trim()); changed.run(); } }
        catch (SQLException ex) { error(ex); }
    }

    public Integer factionId(Player player) {
        return player == null ? null : factions.factionIdForPlayer(player.getDbID());
    }

    public boolean hasFaction(Player player) { return factionId(player) != null; }

    public boolean allShared(Player player) {
        if (player == null) return false;
        Integer faction = factions.factionIdForPlayer(player.getDbID());
        if (faction == null) return false;
        try { return store.allShared(player.getDbID(), faction); }
        catch (SQLException ex) { error(ex); return false; }
    }

    public record DhdDetails(Map<String, String> names, Set<String> shareable, Set<String> shared) {}

    // Build once per address snapshot. Transient entry points and faction grants are not discoveries.
    public DhdDetails dhdDetails(Player player, Set<String> visible) {
        Map<String, String> names = new HashMap<>();
        Set<String> shareable = new HashSet<>(), shared = new HashSet<>();
        try {
            Integer faction = factions.factionIdForPlayer(player.getDbID());
            Set<String> learned = learned(player);
            Set<String> grants = faction == null ? Set.of()
                    : store.sharedKeys(player.getDbID(), player.getUID(), faction);
            for (String address : visible) {
                String id = gateId(address);
                if (id == null) continue;
                String name = store.personalName(player.getUID(), id);
                if (name != null && !name.isBlank()) names.put(address, name);
                if (faction == null || !learned.contains(id)) continue;
                shareable.add(address);
                if (grants.contains(shareKey(id))) shared.add(address);
            }
        } catch (SQLException ex) { error(ex); }
        return new DhdDetails(Map.copyOf(names), Set.copyOf(shareable), Set.copyOf(shared));
    }

    private Set<String> learned(Player player) throws SQLException {
        Set<String> learned = new HashSet<>(store.knownLocal(player.getUID()));
        if (settings.networkEnabled && de.omegazirkel.risingworld.tools.ExternalDataConsent.isGranted(player,
                de.omegazirkel.risingworld.tools.ExternalDataConsent.Purpose.STARGATE))
            learned.addAll(store.known(code(), player.getUID()));
        return learned;
    }

    private String shareKey(String id) throws SQLException {
        return gates.exists(id) ? id : remotePrefix() + id;
    }

    private String remotePrefix() { return remotePrefix(code()); }

    static String remotePrefix(String code) { return "remote:" + code.length() + ":" + code + ":"; }

    public void toggleShare(Player player, String address) {
        Integer faction = factionId(player);
        if (faction == null || address == null) return;
        try {
            String id = gateId(address);
            if (id == null || !learned(player).contains(id)) return;
            if (gates.exists(id) && store.allShared(player.getDbID(), faction)) return;
            String key = shareKey(id);
            boolean shared = store.sharedKeys(player.getDbID(), player.getUID(), faction).contains(key);
            store.setShare(player.getDbID(), player.getUID(), faction, key, !shared);
            changed.run();
        } catch (SQLException ex) { error(ex); }
    }

    /** Recheck learned gates and faction membership against the live book before applying a world action. */
    public int shareWorld(Player player, List<String> addresses, boolean localWorld, boolean revoke) {
        Integer faction = factionId(player);
        if (faction == null) return -1;
        try {
            Set<String> learned = learned(player);
            Set<String> keys = new HashSet<>();
            for (String address : addresses) {
                String id = gateId(address);
                if (id != null && learned.contains(id) && gates.exists(id) == localWorld)
                    keys.add(shareKey(id));
            }
            if (keys.isEmpty() || !faction.equals(factionId(player))) return -1;
            int count = store.setWorldShares(player.getDbID(), player.getUID(), faction, keys, localWorld, revoke);
            changed.run();
            return count;
        } catch (SQLException ex) { error(ex); return -1; }
    }

    public void toggleAll(Player player) {
        if (player == null) return;
        Integer faction = factions.factionIdForPlayer(player.getDbID());
        if (faction == null) return;
        try { store.setAllShared(player.getDbID(), player.getUID(), faction, !store.allShared(player.getDbID(), faction)); changed.run(); }
        catch (SQLException ex) { error(ex); }
    }

    public List<String> sharedFromFaction(Player player) {
        try { return sharedAddresses(player); }
        catch (SQLException ex) { error(ex); return List.of(); }
    }

    private List<String> sharedAddresses(Player player) throws SQLException {
        if (player == null) return List.of();
        Integer faction = factions.factionIdForPlayer(player.getDbID());
        if (faction == null) return List.of();
        Set<String> addresses = new HashSet<>();
        Set<String> personal = learned(player);
        Map<String, Set<String>> knownByOwner = new HashMap<>();
        for (AddressBookStore.Share share : store.shares(faction)) {
            if (share.ownerDbId() == player.getDbID() || !faction.equals(factions.factionIdForPlayer(share.ownerDbId()))) continue;
            Set<String> ownerKnown = knownByOwner.get(share.ownerUid());
            if (ownerKnown == null) {
                ownerKnown = new HashSet<>(store.knownLocal(share.ownerUid()));
                if (settings.networkEnabled && de.omegazirkel.risingworld.tools.ExternalDataConsent.isGranted(player,
                        de.omegazirkel.risingworld.tools.ExternalDataConsent.Purpose.STARGATE))
                    ownerKnown.addAll(store.known(code(), share.ownerUid()));
                knownByOwner.put(share.ownerUid(), ownerKnown);
            }
            boolean remote = !share.all() && share.gateId().startsWith(remotePrefix());
            String key = remote ? share.gateId().substring(remotePrefix().length()) : share.gateId();
            for (String id : share.all() ? ownerKnown : Set.of(key)) {
                if (personal.contains(id) || !ownerKnown.contains(id) || remote == gates.exists(id)) continue;
                String address = remote ? store.address(code(), id) : gates.localAddress(id);
                if (address != null) addresses.add(address);
            }
        }
        return addresses.stream().sorted().toList();
    }

    /** Include locally visible shares and entries without treating them as prior discoveries. */
    public Set<String> knownLocalForDiscovery(Player player) throws SQLException {
        Set<String> known = new HashSet<>(store.knownLocal(player.getUID()));
        for (String address : sharedAddresses(player)) {
            String id = gates.gateByAddress(address);
            if (id != null) known.add(id);
        }
        if (settings.networkEnabled && de.omegazirkel.risingworld.tools.ExternalDataConsent.isGranted(player,
                de.omegazirkel.risingworld.tools.ExternalDataConsent.Purpose.STARGATE)) {
            for (String id : entryAddresses.keySet()) if (gates.exists(id)) known.add(id);
        }
        return known;
    }

    /** Same personal destination for the DHD, diagnostic and wilderness respawn. */
    public LocalGateStore.Gate spawnGate(String uid) {
        try {
            for (String id : store.knownLocal(uid)) {
                var gate = gates.gate(id);
                if (gate != null && SectorAddress.fromWorld(gate.position()).isAccessible()
                        && visuals.position(id) != null) return gate;
            }
        } catch (SQLException ex) { error(ex); }
        return null;
    }

    public List<String> discoveredLocal() throws SQLException { return store.discoveredLocal(); }

    public boolean discoveryAllowed(String uid) { return !closed && discoveryAllowed.test(uid); }

    public void discover(Player player, String gateId) {
        String code = code();
        if (closed || player == null || !player.isConnected() || code == null || code.isBlank()) return;
        try {
            if (store.learn(code, player.getUID(), gateId)) {
                player.sendTextMessage(i18n.get("tc.stargate.addressbook.discovered", player).replace("PH_GATE", network.gateLabel(player, gateId)));
                changed.run();
            }
            sync(player);
        } catch (SQLException ex) { error(ex); }
    }

    /** Records a generated address even if the player disconnects before registration completes. */
    public void learn(String uid, String gateId) {
        if (closed || uid == null || uid.isBlank()) return;
        try { learnDiscovery(uid, gateId); }
        catch (SQLException ex) { error(ex); }
    }

    public boolean learnDiscovery(String uid, String gateId) throws SQLException {
        if (closed || uid == null || uid.isBlank()) return false;
        boolean learned = store.learn(code(), uid, gateId);
        if (learned) changed.run();
        Player player = Server.getPlayerByUID(uid);
        if (player != null && player.isConnected()) sync(player);
        return learned;
    }

    public void sync(Player player) {
        sync(player, null);
    }

    /** Returns true only after a current-code relay snapshot has been applied. */
    public void sync(Player player, Consumer<Boolean> completed) {
        if (closed || player == null || !player.isConnected() || !network.isReady() || !settings.networkEnabled
                || !de.omegazirkel.risingworld.tools.ExternalDataConsent.isGranted(player,
                        de.omegazirkel.risingworld.tools.ExternalDataConsent.Purpose.STARGATE)) {
            if (completed != null) completed.accept(false);
            return;
        }
        String code = code(), uid = player.getUID();
        if (code == null || code.isBlank()) {
            if (completed != null) completed.accept(false);
            return;
        }
        if (completed != null) syncWaiters.computeIfAbsent(uid, ignored -> new ArrayList<>()).add(completed);
        if (!syncing.add(uid)) return;
        try {
            store.movePending(UNASSIGNED, code, uid);
            if (!"LOCAL".equals(code)) store.movePending("LOCAL", code, uid);
            List<String> pending = store.pending(code, uid);
            List<String> sent = new ArrayList<>();
            for (String id : pending) {
                if (sent.size() == 256) break;
                if (!gates.exists(id) || gates.globalAddress(id) != null) sent.add(id);
            }
            network.syncAddressBook(player, sent, snapshot -> {
                syncing.remove(uid);
                List<Consumer<Boolean>> waiters = syncWaiters.remove(uid);
                if (snapshot == null || !code.equals(code())) {
                    complete(waiters, false);
                    return;
                }
                try {
                    List<String> later = new ArrayList<>(store.pending(code, uid));
                    later.removeAll(sent);
                    List<String> before = store.known(code, uid);
                    store.replace(code, uid, snapshot);
                    for (String id : later) store.learn(code, uid, id);
                    if (!before.equals(store.known(code, uid))) changed.run();
                    complete(waiters, true);
                    boolean retry = false;
                    for (String id : later) {
                        if (!pending.contains(id) || !gates.exists(id) || gates.globalAddress(id) != null) {
                            retry = true;
                            break;
                        }
                    }
                    if (retry) sync(player);
                } catch (SQLException ex) {
                    complete(waiters, false);
                    error(ex);
                }
            });
        } catch (SQLException ex) {
            syncing.remove(uid);
            complete(syncWaiters.remove(uid), false);
            error(ex);
        }
    }

    private static void complete(List<Consumer<Boolean>> waiters, boolean current) {
        if (waiters != null) for (Consumer<Boolean> waiter : waiters) waiter.accept(current);
    }

    public void removed(String gateId) {
        try { store.remove(code(), gateId); changed.run(); }
        catch (SQLException ex) { error(ex); }
    }

    public void disconnect(Player player) {
        lastChunks.remove(player.getUID()); lastCodes.remove(player.getUID()); syncing.remove(player.getUID());
        metadataRetries.remove(player.getUID());
        syncWaiters.remove(player.getUID());
    }

    public void check(Player player) {
        if (closed || player == null || !player.isConnected()) return;
        if (!discoveryAllowed.test(player.getUID())) return;
        Vector3i chunk = ChunkUtils.getChunkPosition(player.getPosition());
        String code = code(), uid = player.getUID();
        if (chunk == null) return;
        boolean entered = !chunk.equals(lastChunks.get(uid)) || !code.equals(lastCodes.get(uid));
        if (!entered && System.nanoTime() < metadataRetries.getOrDefault(uid, Long.MAX_VALUE)) return;
        lastChunks.put(uid, chunk);
        lastCodes.put(uid, code);
        try {
            boolean retry = false;
            for (DhdStore.Binding binding : objects.inChunk(chunk.x, chunk.y, chunk.z)) {
                ObjectElement object = World.getObject(binding.object().id(), chunk.x, chunk.y, chunk.z);
                if (object != null && object.isValid() && object.getCreationDate() == binding.createdAt()
                        && object.getTypeID() == binding.type()) {
                    if (entered) discover(player, binding.gateId());
                    if (!collectMetadata(binding.gateId())) retry = true;
                }
            }
            for (DhdModelPlacement model : models.all()) {
                Vector3i modelChunk = ChunkUtils.getChunkPosition(model.x(), model.y(), model.z());
                if (modelChunk != null && modelChunk.equals(chunk) && gates.exists(model.gateId())) {
                    if (entered) discover(player, model.gateId());
                    if (!collectMetadata(model.gateId())) retry = true;
                }
            }
            if (retry) metadataRetries.put(uid, System.nanoTime() + 15_000_000_000L);
            else metadataRetries.remove(uid);
        } catch (SQLException ex) { lastChunks.remove(uid); lastCodes.remove(uid); error(ex); }
    }

    private boolean collectMetadata(String gateId) throws SQLException {
        var position = visuals.position(gateId);
        if (position == null) {
            var gate = gates.gate(gateId);
            if (gate == null) return true;
            position = gate.position();
        }
        return network.collectMetadata(gateId, position);
    }

    private void tick() {
        if (closed) return;
        for (Player player : Server.getAllPlayers()) {
            check(player);
            factionCheck.accept(player);
        }
        plugin.executeDelayed(1f, this::tick);
    }

    private static void error(SQLException ex) { OZStargate.logger().error("Stargate address book database failure: " + ex.getMessage()); }
    @Override public void close() {
        closed = true;
        lastChunks.clear(); lastCodes.clear(); metadataRetries.clear(); syncing.clear(); syncWaiters.clear();
    }
}
