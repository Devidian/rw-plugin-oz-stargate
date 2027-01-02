package de.omegazirkel.risingworld.stargate.network;

import java.sql.SQLException;
import java.nio.charset.StandardCharsets;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.stargate.PluginSettings;
import de.omegazirkel.risingworld.stargate.addressbook.AddressBookService;
import de.omegazirkel.risingworld.stargate.audio.GateAudioTiming;
import de.omegazirkel.risingworld.stargate.transfer.TransferService;
import de.omegazirkel.risingworld.stargate.sector.LocalSectorStore;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;
import de.omegazirkel.risingworld.stargate.sector.LocalDialService;
import de.omegazirkel.risingworld.stargate.ui.StargateChat;
import de.omegazirkel.risingworld.stargate.ui.GatePresentation;
import de.omegazirkel.risingworld.stargate.ui.StargatePlayerPluginSettings;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.privacy.ErasureMessageSigner;
import de.omegazirkel.risingworld.tools.ServerThreadDispatcher;
import de.omegazirkel.risingworld.tools.WSClientEndpoint;
import de.omegazirkel.risingworld.tools.WebSocketHandler;
import net.risingworld.api.Plugin;
import net.risingworld.api.Server;
import net.risingworld.api.World;
import net.risingworld.api.objects.Player;
import net.risingworld.api.objects.world.Chunk;
import net.risingworld.api.utils.Quaternion;
import net.risingworld.api.utils.Utils.ChunkUtils;
import net.risingworld.api.utils.Vector3f;
import net.risingworld.api.utils.Vector3i;

/** Gate commands and relay protocol. All game API work runs on the server thread. */
public final class GateNetworkClient implements WebSocketHandler {
    @FunctionalInterface public interface RegistrationHandler {
        void save(String gateId, Vector3f position, Quaternion rotation) throws SQLException;
    }
    private record Request(String type, String playerUid, Vector3f position, Quaternion rotation, String gateId,
            String sourceGateId, Consumer<List<String>> addresses, RegistrationHandler registration, boolean discoverOnOpen) { }
    public record DialWindow(String sourceGateId, String targetGateId, String host, int port, long expiresAt) { }
    public record WorldInfo(String serverId, String name, boolean online) { }
    public record GateMetadata(String serverId, SectorAddress sector, String region, String biome) { }

    private final OZStargate plugin;
    private final PluginSettings settings;
    private final I18n i18n;
    private final LocalGateStore gates;
    private final LocalSectorStore sectors;
    private final ServerThreadDispatcher dispatcher;
    private final Gson gson = new Gson();
    private final Map<String, Request> requests = new HashMap<>();
    public record GateView(String state, String direction, String peerGateId, int chevrons, boolean ready,
            int stepMillis, long stepStartedNanos, long openedNanos) {
        public GateView(String state, String direction, String peerGateId, int chevrons, boolean ready) {
            this(state, direction, peerGateId, chevrons, ready, GateAudioTiming.DIAL_STEP_MS, System.nanoTime(), 0);
        }
        public GateView(String state, String direction, String peerGateId, int chevrons, boolean ready,
                int stepMillis, long stepStartedNanos) {
            this(state, direction, peerGateId, chevrons, ready, stepMillis, stepStartedNanos, 0);
        }
    }
    private final RemoteGateState remoteStates = new RemoteGateState();
    private boolean incomingAnimationTickQueued;
    private record DialTiming(int stepMillis, long startedNanos) { }
    private final Map<String, DialTiming> dialTimings = new HashMap<>();
    private final Map<String, Integer> chevrons = new HashMap<>();
    private final Map<String, String> pendingDials = new HashMap<>();
    private Runnable stateObserver = () -> { };
    private Runnable visualStateObserver = () -> { };
    private Runnable dhdVisualStateObserver = () -> { };
    private Consumer<String> gateDeletedObserver = id -> { };
    private de.omegazirkel.risingworld.stargate.DiscordEvents discordEvents;
    private boolean dialSequenceSupported;
    private boolean entryGatesSupported;
    private String entryGatesRequestId;
    private boolean metadataSupported;
    private Runnable metadataObserver = () -> { };
    private final Map<String, GateMetadata> sentMetadata = new HashMap<>();
    private record MetadataRequest(String gateId, GateMetadata data) { }
    private final Map<String, MetadataRequest> metadataRequests = new HashMap<>();
    private List<WorldInfo> worlds = List.of();
    private String catalogCode;
    private final Map<String, DialWindow> windows = new HashMap<>();
    private TransferService transfers;
    private LocalDialService localDial;
    private AddressBookService addressBook;
    private Function<String, GateView> artificialView = id -> null;
    private Predicate<String> artificialReserved = id -> false;
    private Function<String, GateView> discoveryView = id -> null;
    private Predicate<String> discoveryReserved = id -> false;
    private WSClientEndpoint socket;
    private String networkCode;
    private String serverId;
    private boolean relayErasureSupported;
    private String erasureProbeId;
    private final Map<String, Boolean> erasureRequests = new HashMap<>();
    private boolean hostMissing;
    private String detectedHost;
    private String hostLookupRequestId;
    private String challengeRequestId;
    private String initRequestId;
    private String compatibilityRequestId;
    private boolean compatibilitySupported;
    private String waitForWorldId;
    private String expectedNetworkCode;
    private boolean recoveringPreviousMembership;
    private String passwordUpdateId;
    private boolean transferEndpointSupported;
    private boolean relayCredentialsSupported;
    private boolean passwordSynchronized;
    private boolean registeredPasswordProtected;
    private static final String LOCAL_PREFIX = "LOCAL";

    public void setGateDeletedObserver(Consumer<String> observer) { gateDeletedObserver = observer; }
    public void setDiscordEvents(de.omegazirkel.risingworld.stargate.DiscordEvents events) { discordEvents = events; }

    public void setStateObserver(Runnable observer) { stateObserver = observer; }
    public void setMetadataObserver(Runnable observer) { metadataObserver = observer; }

    public List<WorldInfo> worlds(Player player) {
        if (player == null || !settings.networkEnabled || !consented(player)) return List.of();
        if (isReady() && !metadataSupported) return List.of();
        return worlds;
    }

    /** The caller supplies visible local addresses and verified current faction grants. */
    public GateMetadata metadata(Player player, String address) {
        return metadata(player, address, Set.of());
    }

    public GateMetadata metadata(Player player, String address, Set<String> authorizedShares) {
        if (address == null) return null;
        try {
            String local = gates.gateByAddress(address);
            if (local != null) return gates.metadata().local(local);
            if (player == null || !settings.networkEnabled || !consented(player) || addressBook == null) return null;
            String id = addressBook.visibleRemoteId(player, address, authorizedShares);
            if (id == null) return null;
            if (catalogCode == null || isReady() && !metadataSupported)
                return new GateMetadata(null, null, null, null);
            GateMetadata remote = gates.metadata().remote(catalogCode, id);
            return remote != null && worlds.stream().anyMatch(world -> world.serverId().equals(remote.serverId()))
                    ? remote : new GateMetadata(null, null, null, null);
        } catch (SQLException ex) {
            OZStargate.logger().error("Cannot read Stargate metadata: " + ex.getMessage());
            return null;
        }
    }

    private void loadCatalog(String code) {
        worlds = List.of();
        catalogCode = code == null || code.isBlank() ? null : code;
        if (catalogCode == null) return;
        try { worlds = gates.metadata().worlds(code); }
        catch (SQLException ex) { OZStargate.logger().error("Cannot load Stargate worlds: " + ex.getMessage()); }
    }

    private void updateWorlds(JsonObject payload) {
        if (!metadataSupported || catalogCode == null) return;
        List<WorldInfo> snapshot = GateMetadataProtocol.worlds(payload, serverId);
        if (snapshot == null || snapshot.equals(worlds)) return;
        worlds = snapshot;
        try { gates.metadata().updateWorlds(catalogCode, snapshot); }
        catch (SQLException ex) { OZStargate.logger().error("Cannot cache Stargate worlds: " + ex.getMessage()); }
    }

    private void cacheMetadata(String id, JsonObject gate) {
        if (!metadataSupported || catalogCode == null) return;
        GateMetadata data = GateMetadataProtocol.read(gate);
        if (data == null || data.serverId().equals(serverId)) return;
        try { gates.metadata().updateRemote(catalogCode, id, data); }
        catch (SQLException ex) { OZStargate.logger().error("Cannot cache Stargate metadata: " + ex.getMessage()); }
    }

    private void removeMetadata(String id) {
        if (catalogCode == null) return;
        try { gates.metadata().removeRemote(catalogCode, id); }
        catch (SQLException ex) { OZStargate.logger().error("Cannot remove Stargate metadata: " + ex.getMessage()); }
    }

    private GateMetadata localMetadata(String id) {
        try { return gates.metadata().local(id); }
        catch (SQLException ex) {
            OZStargate.logger().error("Cannot read local Stargate metadata: " + ex.getMessage());
            return null;
        }
    }

    /** Sample the physical gate only when its chunk is already available. */
    public boolean collectMetadata(String id, Vector3f position) {
        try {
            Vector3i location = ChunkUtils.getChunkPosition(position);
            if (location == null) return false;
            Chunk chunk = World.getChunk(location.x, location.z);
            if (chunk == null || !chunk.isValid()) return false;
            var region = World.getRegion(position);
            var biome = World.getBiome(position);
            String regionName = region == null ? null : metadataName(region.name);
            String biomeName = biome == null ? null : metadataName(biome.name);
            if (gates.metadata().updateLocal(id, regionName, biomeName)) {
                syncMetadata(id);
                metadataObserver.run();
            }
            return regionName != null && biomeName != null;
        } catch (SQLException | RuntimeException ex) {
            OZStargate.logger().error("Cannot collect Stargate metadata: " + ex.getMessage());
            return false;
        }
    }

    private static String metadataName(String name) {
        if (name == null || !name.trim().matches("[\\p{L}\\p{N}_ -]{1,64}")) return null;
        return name.trim();
    }

    private void syncMetadata(String id) {
        if (!metadataSupported || !settings.networkEnabled || !isReady() || registrationPending(id)) return;
        if (globalAddress(id) == null) return;
        GateMetadata data = localMetadata(id);
        if (data == null || data.equals(sentMetadata.get(id))) return;
        String requestId = UUID.randomUUID().toString();
        if (!send("setGateMetadata", requestId, GateMetadataProtocol.payload(id, data), networkCode)) return;
        sentMetadata.put(id, data);
        metadataRequests.put(requestId, new MetadataRequest(id, data));
        plugin.executeDelayed(15f, () -> {
            if (metadataRequests.remove(requestId) != null && sentMetadata.remove(id, data)) syncMetadata(id);
        });
    }

    public void setVisualStateObserver(Runnable observer) { visualStateObserver = observer; }
    public void setDhdVisualStateObserver(Runnable observer) { dhdVisualStateObserver = observer; }

    private void notifyStateObservers() {
        stateObserver.run();
        dhdVisualStateObserver.run();
        visualStateObserver.run();
    }

    public GateView gateView(String gateId) {
        GateView artificial = artificialView.apply(gateId);
        if (artificial != null) return artificial;
        artificial = discoveryView.apply(gateId);
        if (artificial != null) return artificial;
        GateView remote = remoteGateView(gateId);
        return localDial == null ? remote : localDial.view(gateId, remote);
    }

    public GateView remoteGateView(String gateId) {
        RemoteGateState.GateState state = remoteStates.get(gateId);
        Request pending = requests.get(pendingDials.get(gateId));
        DialTiming timing = dialTimings.get(gateId);
        return new GateView(state == null ? (pending == null ? "IDLE" : "OUTGOING") : state.state(),
                state == null ? "OUTGOING" : state.direction(),
                state == null ? (pending == null ? "" : pending.gateId()) : state.peerGateId(),
                state != null && "INCOMING".equals(state.state())
                        ? remoteStates.hasIncoming(gateId)
                                ? Math.min(7, 1 + (int) ((System.nanoTime() - remoteStates.incomingAt(gateId))
                                        / (GateAudioTiming.INCOMING_CHEVRON_MS * 1_000_000L))) : 0
                        : chevrons.getOrDefault(gateId, 0), isReady() && dialSequenceSupported,
                timing == null ? GateAudioTiming.DIAL_STEP_MS : timing.stepMillis(), timing == null ? 0 : timing.startedNanos(), remoteStates.openedAt(gateId));
    }

    public void requestAddresses(Player player, Consumer<List<String>> callback) {
        callback.accept(addressBook == null ? List.of() : addressBook.knownAddresses(player));
    }

    public void refreshAddressBook(Player player) {
        if (addressBook != null) addressBook.sync(player);
    }

    public void syncAddressBook(Player player, List<String> pending, Consumer<List<String>> callback) {
        if (!isReady()) { callback.accept(null); return; }
        sendRequest("syncAddressBook", player, Map.of("uid", player.getUID(), "pending", pending),
                null, null, null, null, callback);
    }

    public void syncEntryGate() {
        if (!isReady() || !entryGatesSupported || !settings.networkEnabled) return;
        try {
            String id = gates.entryGate();
            if (id != null && (gates.globalAddress(id) == null || registrationPending(id))) return;
            Map<String, Object> payload = new HashMap<>();
            payload.put("gateId", id);
            send("setEntryGate", UUID.randomUUID().toString(), payload, networkCode);
        } catch (SQLException ex) {
            OZStargate.logger().error("Cannot sync Stargate entry gate: " + ex.getMessage());
        }
    }

    private void refreshEntryGates() {
        if (isReady() && entryGatesSupported && settings.networkEnabled) {
            entryGatesRequestId = UUID.randomUUID().toString();
            send("getEntryGates", entryGatesRequestId, Map.of(), networkCode);
        }
    }

    private void clearRequests() {
        List<Request> prior = new ArrayList<>(requests.values());
        requests.clear(); pendingDials.clear(); chevrons.clear(); dialTimings.clear();
        for (Request request : prior) if (request.addresses() != null) request.addresses().accept(null);
    }

    public boolean isReady() {
        return networkCode != null && socket != null && socket.isConnected();
    }

    private boolean hasErasureKey() {
        String key = System.getenv("STARGATE_ERASURE_KEY");
        return key != null && key.matches("[a-f0-9]{64}");
    }

    public boolean erasureReady() {
        return isReady() && relayErasureSupported && hasErasureKey();
    }

    public boolean erasePlayer(String requestId, String uid) throws java.security.GeneralSecurityException {
        if (erasureRequests.remove(requestId, true)) return true;
        if (!erasureReady()) return false;
        erasureRequests.putIfAbsent(requestId, false);
        sendErasureMessage("erasePlayer", "stargate-player-erasure", requestId, uid);
        return false;
    }

    private void sendErasureMessage(String event, String domain, String requestId, String uid)
            throws java.security.GeneralSecurityException {
        long issuedAt = System.currentTimeMillis();
        String signature = ErasureMessageSigner.sign(System.getenv("STARGATE_ERASURE_KEY"), domain,
                serverId, networkCode, requestId, uid, Long.toString(issuedAt));
        send(event, requestId, Map.of("uid", uid, "issuedAt", issuedAt, "signature", signature), networkCode);
    }
    public String networkCode() { return networkCode; }

    /** Setup also waits for requests which have not yet received a relay state update. */
    public boolean isIdleForSetup(String gateId) {
        GateView view = gateView(gateId);
        return view.ready() && isIdleForArtificialArrival(gateId);
    }

    public boolean isIdleForArtificialArrival(String gateId) {
        GateView view = gateView(gateId);
        return "IDLE".equals(view.state())
                && requests.values().stream().noneMatch(r -> gateId.equals(r.sourceGateId()) || gateId.equals(r.gateId()))
                && windows.values().stream().noneMatch(w -> gateId.equals(w.sourceGateId()) && w.expiresAt() > System.currentTimeMillis());
    }

    public boolean hasPendingUnregister(String gateId) {
        return requests.values().stream().anyMatch(r -> "unregisterGate".equals(r.type()) && gateId.equals(r.gateId()));
    }

    public boolean hasPendingRegistration(SectorAddress address) {
        return requests.values().stream().anyMatch(request ->
                "registerGate".equals(request.type()) && request.position() != null
                        && address.equals(SectorAddress.fromWorld(request.position())));
    }

    public GateNetworkClient(OZStargate plugin, PluginSettings settings, I18n i18n,
            LocalGateStore gates, LocalSectorStore sectors) {
        this(plugin, settings, i18n, gates, sectors, new ServerThreadDispatcher(plugin));
    }

    GateNetworkClient(OZStargate plugin, PluginSettings settings, I18n i18n,
            LocalGateStore gates, LocalSectorStore sectors, ServerThreadDispatcher dispatcher) {
        this.plugin = plugin;
        this.settings = settings;
        this.i18n = i18n;
        this.gates = gates;
        this.sectors = sectors;
        this.dispatcher = dispatcher;
    }

    public void setTransfers(TransferService transfers) { this.transfers = transfers; }
    public void setLocalDial(LocalDialService localDial) { this.localDial = localDial; }
    public void setAddressBook(AddressBookService addressBook) { this.addressBook = addressBook; }
    public void setArtificialArrival(Function<String, GateView> view, Predicate<String> reserved) {
        artificialView = view;
        artificialReserved = reserved;
    }
    public void setArtificialDiscovery(Function<String, GateView> view, Predicate<String> reserved) {
        discoveryView = view;
        discoveryReserved = reserved;
    }
    public boolean isArtificialReserved(String gateId) {
        return artificialReserved.test(gateId) || discoveryReserved.test(gateId);
    }
    public void refreshViews() { notifyStateObservers(); }

    public DialWindow openWindow(String targetGateId) {
        DialWindow window = windows.get(targetGateId);
        if (window == null || window.expiresAt() <= System.currentTimeMillis()) return null;
        return window;
    }

    public long closingAtNanos(String gateId) {
        GateView artificial = artificialView.apply(gateId);
        if (artificial == null) artificial = discoveryView.apply(gateId);
        if (artificial != null) return "OPEN".equals(artificial.state())
                ? artificial.openedNanos() + 10_000_000_000L : 0L;
        Long local = localDial == null ? null : localDial.closingAtNanos(gateId);
        return local == null ? remoteStates.closingAt(gateId) : local;
    }

    public boolean transfer(String type, String requestId, Map<String, ?> payload) {
        Object uid = payload.get("uid");
        if (uid instanceof String playerUid && !consented(Server.getPlayerByUID(playerUid))) return false;
        return isReady() && send(type, requestId, payload, networkCode);
    }

    public boolean transferEndpointSupported() { return transferEndpointSupported; }

    public boolean acceptsTransferCredentials() {
        return transferEndpointSupported && relayCredentialsSupported;
    }

    public boolean acceptsNativeTransfer() {
        return !Server.isPassworded() || registeredPasswordProtected && passwordSynchronized
                && !settings.serverPassword.isEmpty();
    }

    public void syncServerPassword() {
        passwordSynchronized = false;
        if (!isReady()) return;
        registeredPasswordProtected = Server.isPassworded();
        if (!relayCredentialsSupported) {
            if (registeredPasswordProtected || !settings.serverPassword.isEmpty())
                OZStargate.logger().warn("Stargate password-protected travel requires authenticated relay credential support");
            return;
        }
        passwordUpdateId = UUID.randomUUID().toString();
        if (!send("updateServerPassword", passwordUpdateId, Map.of(
                "password", settings.serverPassword, "passwordProtected", registeredPasswordProtected), networkCode)) {
            passwordUpdateId = null;
            OZStargate.logger().warn("Cannot synchronize the local Stargate server password");
        }
    }

    public void start() {
        // World settings are loaded after construction. Offline catalogs must use the active world.
        loadCatalog(settings.networkCodeTrusted);
        if (!settings.networkEnabled) return;
        String uri = settings.relayUrl;
        if (!uri.startsWith("wss://") && !uri.startsWith("ws://")) {
            OZStargate.logger().error("Invalid Stargate relay URL");
            return;
        }
        String key = serverKey();
        if (!key.isEmpty() && (!key.matches("[a-f0-9]{64}") || !uri.startsWith("wss://"))) {
            OZStargate.logger().error("Stargate relay identity requires a valid server key and WSS");
            return;
        }
        WSClientEndpoint endpoint = new WSClientEndpoint(uri, this);
        socket = endpoint;
        // A plugin reload can enable Stargate before Tools has read the global WebSocket switch.
        plugin.executeDelayed(.1f, () -> {
            if (socket == endpoint) endpoint.init();
        });
    }

    public void reload() {
        stopSocket();
        networkCode = null;
        clearRequests();
        remoteStates.clear();
        dialSequenceSupported = false;
        entryGatesSupported = false;
        entryGatesRequestId = null;
        if (addressBook != null) addressBook.setEntryGates(Map.of());
        hostMissing = false;
        detectedHost = null;
        hostLookupRequestId = null;
        windows.clear();
        notifyStateObservers();
        start();
    }

    public void close() {
        dispatcher.close();
        stopSocket();
        clearRequests();
        remoteStates.clear();
        dialSequenceSupported = false;
        windows.clear();
    }

    private void stopSocket() {
        clearTransferSession();
        if (socket != null) {
            socket.setHandler(null);
            socket.shutdown();
        }
        socket = null;
    }

    private void clearTransferSession() {
        metadataSupported = false;
        sentMetadata.clear();
        metadataRequests.clear();
        entryGatesRequestId = null;
        worlds = worlds.stream().map(world -> new WorldInfo(world.serverId(), world.name(), false)).toList();
        challengeRequestId = null;
        initRequestId = null;
        compatibilityRequestId = null;
        compatibilitySupported = false;
        waitForWorldId = null;
        expectedNetworkCode = null;
        recoveringPreviousMembership = false;
        passwordUpdateId = null;
        transferEndpointSupported = false;
        relayCredentialsSupported = false;
        passwordSynchronized = false;
        registeredPasswordProtected = false;
        if (transfers != null) transfers.clearEndpoints();
    }

    private static String serverKey() {
        return System.getenv().getOrDefault("STARGATE_SERVER_KEY", "");
    }

    @Override public void onConnected(WSClientEndpoint endpoint) {
        dispatcher.dispatch(() -> {
            if (endpoint != socket) return;
            networkCode = null;
            registerNetwork(null);
        });
    }

    private void registerNetwork(String challenge) {
        String previousCode = settings.networkCodeTrusted;
        boolean holdMembership = recoveringPreviousMembership || transfers != null && transfers.hasUnresolvedCustody();
        if (holdMembership && previousCode.isBlank()) {
            OZStargate.logger().warn("Stargate network registration requires its previous code to reconcile unresolved transfers");
            return;
        }
        boolean automaticV2 = !holdMembership && settings.automaticNetworkV2 && settings.networkCodeOverride.isBlank();
        if (automaticV2 && !World.isInitialized()) {
            awaitWorldInitialization();
            return;
        }
        if ((automaticV2 || previousCode.startsWith("v2:")) && !compatibilitySupported) {
            compatibilityRequestId = UUID.randomUUID().toString();
            send("getNetworkCompatibility", compatibilityRequestId, Map.of(), null);
            return;
        }
        NetworkCompatibilityProfile.Assessment profile = automaticV2
                ? NetworkCompatibilityProfile.current(settings.forbidChangeGameMode) : null;
        if (profile != null && profile.code() == null) {
            OZStargate.logger().warn("Stargate V2 membership unavailable: " + profile.unknown());
            return;
        }
        String host = settings.relayAdvertisedHost;
        if (host == null || host.isBlank()) {
            if (detectedHost == null) {
                hostMissing = true;
                hostLookupRequestId = UUID.randomUUID().toString();
                if (!send("resolveHost", hostLookupRequestId, Map.of(), null))
                    OZStargate.logger().warn("Cannot request public game-server host from relay");
                return;
            }
            host = detectedHost;
        }
        if (host == null || host.isBlank() || host.contains("/") || host.contains(":")) {
            hostMissing = true;
            OZStargate.logger().error("Cannot resolve game-server host; set relay.advertisedHost in Stargate settings");
            return;
        }
        hostMissing = false;
        if (challenge == null && !serverKey().isEmpty()) {
            challengeRequestId = UUID.randomUUID().toString();
            if (!send("getServerChallenge", challengeRequestId, Map.of(), null))
                OZStargate.logger().warn("Cannot request Stargate relay authentication challenge");
            return;
        }
        Map<String, String> world = new HashMap<>();
        for (String key : List.of("World_GameMode", "World_OreAmount", "Settings_BlueprintsRequireResources",
                "Settings_GameMode", "Settings_OreSmeltingDurationFactor")) {
            String value = Server.getOption(key);
            world.put(key, value == null || value.isBlank() ? "(unset)" : value.trim());
        }
        List<String> plugins = new ArrayList<>();
        for (Plugin candidate : plugin.getAllPlugins()) {
            plugins.add(candidate.getDescription("name") + ":" + candidate.getDescription("version"));
        }
        int port = Server.getPort();
        String identity = host + ":" + port + "/" + World.getName();
        Map<String, Object> payload = new HashMap<>();
        payload.put("dialSequenceVersion", 1);
        payload.put("transferEndpoint", true);
        payload.put("serverCredentials", !serverKey().isEmpty());
        registeredPasswordProtected = Server.isPassworded();
        payload.put("passwordProtected", registeredPasswordProtected);
        payload.put("travelEnabled", settings.networkEnabled);
        payload.put("gateMetadata", true);
        serverId = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString();
        payload.put("serverId", serverId);
        payload.put("name", Server.getName());
        payload.put("host", host);
        payload.put("port", port);
        payload.put("world", world);
        payload.put("plugins", plugins);
        payload.put("forbiddenActions", Map.of("ChangeGameMode", settings.forbidChangeGameMode));
        payload.put("override", holdMembership && !previousCode.startsWith("v2:") ? previousCode : settings.networkCodeOverride);
        if (compatibilitySupported) payload.put("compatibilityProtocol", 2);
        if (holdMembership) payload.put("custodyNetworkCode", previousCode);
        if (profile != null) {
            payload.put("automaticNetworkVersion", 2);
            payload.put("compatibilityProfile", profile.wireProfile());
        }
        expectedNetworkCode = holdMembership ? previousCode : profile == null ? null : profile.code();
        if (challenge != null) {
            try {
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(HexFormat.of().parseHex(serverKey()), "HmacSHA256"));
                String signed = String.join("\n", "stargate-server-init", serverId, challenge);
                payload.put("serverProof", HexFormat.of().formatHex(mac.doFinal(signed.getBytes(StandardCharsets.UTF_8))));
            } catch (GeneralSecurityException | IllegalArgumentException ex) {
                OZStargate.logger().error("Cannot sign Stargate relay authentication challenge");
                return;
            }
        }
        initRequestId = UUID.randomUUID().toString();
        send("initNetwork", initRequestId, payload, null);
    }

    private void awaitWorldInitialization() {
        if (waitForWorldId != null) return;
        String id = UUID.randomUUID().toString();
        waitForWorldId = id;
        plugin.executeDelayed(1f, () -> {
            if (!id.equals(waitForWorldId)) return;
            waitForWorldId = null;
            if (socket != null && socket.isConnected()) registerNetwork(null);
        });
    }

    public void showCompatibility(Player player) {
        NetworkCompatibilityProfile.Assessment profile = NetworkCompatibilityProfile.current(settings.forbidChangeGameMode);
        String prefix = "tc.stargate.network.compatibility.";
        String mode = !settings.networkCodeOverride.isBlank() ? "manual"
                : settings.automaticNetworkV2 ? "v2" : "legacy";
        StargateChat.debug(player, i18n.get(prefix + "mode", player)
                .replace("PH_MODE", i18n.get(prefix + mode, player)));
        for (String field : NetworkCompatibilityProfile.FIELDS) {
            String reason = profile.unknown().get(field);
            String value = reason == null ? profile.values().get(field).toString() : i18n.get(prefix + reason, player);
            StargateChat.debug(player, i18n.get(prefix + "field", player)
                    .replace("PH_FIELD", i18n.get(prefix + field, player)).replace("PH_VALUE", value));
        }
        String code = profile.code();
        StargateChat.debug(player, i18n.get(prefix + "prospective", player)
                .replace("PH_CODE", code == null ? i18n.get(prefix + "unavailable", player) : code));
    }

    @Override public void onDisconnected() {
        dispatcher.dispatch(() -> {
            boolean wasReady = networkCode != null;
            networkCode = null;
            detectedHost = null;
            hostLookupRequestId = null;
            dialSequenceSupported = false;
            entryGatesSupported = false;
            clearTransferSession();
            if (addressBook != null) addressBook.setEntryGates(Map.of());
            clearRequests();
            windows.clear();
            remoteStates.clear();
            notifyStateObservers();
            if (wasReady && discordEvents != null) discordEvents.networkDisconnected();
        });
    }

    @Override public void onTextMessage(String text) {
        try {
            JsonObject message = JsonParser.parseString(text).getAsJsonObject();
            if (message.get("v").getAsInt() != 1 || !message.has("type") || !message.has("requestId")
                    || !message.has("payload") || !message.get("payload").isJsonObject()) return;
            dispatcher.dispatch(() -> handle(message));
        } catch (RuntimeException ex) {
            OZStargate.logger().warn("Invalid Stargate relay response");
        }
    }

    private void handle(JsonObject message) {
        String type = message.get("type").getAsString();
        String requestId = message.get("requestId").getAsString();
        JsonObject payload = message.getAsJsonObject("payload");
        if (type.equals("playerErased")) {
            erasureRequests.replace(requestId, true);
            return;
        }
        if (type.equals("playerErasurePending")) return;
        if (type.equals("erasureAvailable")) {
            relayErasureSupported = requestId.equals(erasureProbeId);
            return;
        }
        if (type.equals("hostResolved")) {
            if (!requestId.equals(hostLookupRequestId) || !settings.relayAdvertisedHost.isBlank()) return;
            hostLookupRequestId = null;
            String host = payload.has("host") ? payload.get("host").getAsString() : "";
            if (!isPublicIpv4(host)) {
                OZStargate.logger().error("Relay did not provide a usable public game-server IP");
                return;
            }
            detectedHost = host;
            registerNetwork(null);
            return;
        }
        if (requestId.equals(compatibilityRequestId)) {
            compatibilityRequestId = null;
            JsonElement versions = payload.get("versions");
            if (type.equals("networkCompatibility") && versions != null && versions.isJsonArray()
                    && versions.getAsJsonArray().contains(new JsonPrimitive(2))) {
                compatibilitySupported = true;
                registerNetwork(null);
            } else OZStargate.logger().warn("Stargate network V2 requires a compatible relay");
            return;
        }
        if (type.equals("serverChallenge")) {
            if (!requestId.equals(challengeRequestId)) return;
            challengeRequestId = null;
            JsonElement value = payload.get("challenge");
            if (value != null && value.isJsonPrimitive() && value.getAsString().matches("[a-f0-9]{64}"))
                registerNetwork(value.getAsString());
            return;
        }
        if (requestId.equals(passwordUpdateId)) {
            passwordUpdateId = null;
            passwordSynchronized = type.equals("serverPasswordUpdated");
            if (!passwordSynchronized) OZStargate.logger().warn("Stargate relay did not synchronize the local server password");
            if (transfers != null) transfers.resume();
            return;
        }
        if (type.equals("error") && requestId.equals(initRequestId)) {
            initRequestId = null;
            if (!recoveringPreviousMembership && !settings.networkCodeTrusted.isBlank() && payload.has("code")
                    && payload.get("code").getAsString().equals("network_custody_pending")) {
                recoveringPreviousMembership = true;
                OZStargate.logger().warn("Stargate will keep its previous membership until outstanding transfers settle");
                registerNetwork(null);
                return;
            }
        }
        if (type.equals("networkReady")) {
            if (!requestId.equals(initRequestId)) return;
            initRequestId = null;
            String acceptedCode = payload.get("networkCode").getAsString();
            if (expectedNetworkCode != null && !expectedNetworkCode.equals(acceptedCode)) {
                OZStargate.logger().error("Stargate relay returned an unexpected network membership");
                return;
            }
            boolean changed = payload.has("changed") && payload.get("changed").getAsBoolean();
            String previousCode = settings.networkCodeTrusted;
            networkCode = acceptedCode;
            relayErasureSupported = false;
            dialSequenceSupported = payload.has("dialSequenceVersion") && payload.get("dialSequenceVersion").getAsInt() == 1;
            if (addressBook != null && previousCode != null && !previousCode.isBlank()
                    && !previousCode.equals(networkCode) && !addressBook.migrateLocalGates(previousCode, networkCode)) {
                OZStargate.logger().error("Stargate address book code migration failed; retrying relay connection");
                plugin.executeDelayed(5f, this::reload);
                networkCode = null;
                return;
            }
            settings.trustNetworkCode(networkCode);
            transferEndpointSupported = payload.has("transferEndpoint") && payload.get("transferEndpoint").getAsBoolean();
            relayCredentialsSupported = !serverKey().isEmpty() && settings.relayUrl.startsWith("wss://")
                    && payload.has("serverCredentials") && payload.get("serverCredentials").getAsBoolean();
            syncServerPassword();
            if (hasErasureKey() && payload.has("playerErasure") && payload.get("playerErasure").getAsBoolean()) {
                erasureProbeId = UUID.randomUUID().toString();
                try {
                    sendErasureMessage("erasureProbe", "stargate-erasure-probe", erasureProbeId, "_");
                } catch (java.security.GeneralSecurityException ex) {
                    OZStargate.logger().warn("Could not sign Stargate erasure probe");
                }
            }
            if (detectedHost != null) settings.setDetectedHost(detectedHost);
            detectedHost = null;
            OZStargate.logger().info("Stargate network ready: " + networkCode);
            if (discordEvents != null) {
                discordEvents.networkConnected();
                if (changed) discordEvents.networkCodeChanged(settings.networkCodeOverride.isBlank()
                        ? "tc.stargate.discord.events.reason_profile"
                        : "tc.stargate.discord.events.reason_override");
            }
            entryGatesSupported = payload.has("entryGates") && payload.get("entryGates").getAsBoolean();
            metadataSupported = payload.has("gateMetadata") && payload.get("gateMetadata").getAsBoolean();
            loadCatalog(networkCode);
            syncLocalGates();
            syncEntryGate();
            refreshEntryGates();
            syncLegacyLocalAddresses();
            syncAliases();
            for (Player online : Server.getAllPlayers()) updatePlayer(online);
            notifyStateObservers();
            if (transfers != null && passwordUpdateId == null) transfers.resume();
            return;
        }
        if (type.equals("entryGatesChanged")) { refreshEntryGates(); return; }
        if (type.equals("entryGateSet")) { refreshEntryGates(); return; }
        if (type.equals("entryGates")) {
            if (!requestId.equals(entryGatesRequestId)) return;
            entryGatesRequestId = null;
            updateWorlds(payload);
            Map<String, String> entries = new HashMap<>();
            for (JsonElement row : payload.getAsJsonArray("gates")) {
                JsonObject gate = row.getAsJsonObject();
                String id = gate.get("gateId").getAsString();
                String address = gate.get("address").getAsString();
                entries.put(id, address);
                cacheMetadata(id, gate);
                if (addressBook != null) addressBook.setGateDetails(id, address,
                        gate.has("localAddress") && !gate.get("localAddress").isJsonNull()
                                ? gate.get("localAddress").getAsString() : null,
                        gate.has("alias") ? gate.get("alias").getAsString() : "");
            }
            if (addressBook != null) addressBook.setEntryGates(entries);
            return;
        }
        if (type.equals("gateState")) { handleGateState(payload); return; }
        if (type.equals("addressRemoved")) {
            if (addressBook != null && payload.has("gateId")) {
                String id = payload.get("gateId").getAsString();
                removeMetadata(id);
                addressBook.removed(id);
            }
            return;
        }
        MetadataRequest metadataRequest = metadataRequests.remove(requestId);
        if (metadataRequest != null) {
            if (!type.equals("gateMetadataSet")) {
                sentMetadata.remove(metadataRequest.gateId(), metadataRequest.data());
                if (type.equals("error")) OZStargate.logger().warn("Stargate gate metadata rejected: " + payload);
            }
            return;
        }
        if (type.equals("dialProgress")) {
            Request pending = requests.get(requestId);
            if (pending != null && pending.type().equals("dialGate")) {
                Player player = Server.getPlayerByUID(pending.playerUid());
                int chevron = payload.get("chevron").getAsInt();
                chevrons.put(pending.sourceGateId(), chevron);
                int stepMs = payload.has("stepMs") ? payload.get("stepMs").getAsInt() : GateAudioTiming.DIAL_STEP_MS;
                dialTimings.put(pending.sourceGateId(), new DialTiming(Math.max(1, Math.min(10000, stepMs)), System.nanoTime()));
                notifyStateObservers();
                if (chevron == 0) tell(player, "dial_started", "PH_GATE", pending.gateId());
                else tell(player, "dial_chevron", "PH_CHEVRON", Integer.toString(chevron));
            }
            return;
        }
        if (type.equals("dialIn")) { handleDialIn(payload); return; }
        if (transfers != null) {
            switch (type) {
                case "incomingTransfer" -> { transfers.incoming(payload); return; }
                case "transferAccepted" -> { transfers.accepted(payload); return; }
                case "transferEndpoint" -> { transfers.endpoint(requestId, payload); return; }
                case "transferReleased" -> { transfers.released(payload); return; }
                case "transferFailed", "transferAborted" -> { transfers.failed(payload); return; }
                case "transferDone", "transferDoneAck" -> { transfers.done(payload); return; }
                case "transferCancelled" -> { transfers.cancelled(payload); return; }
                case "transferClaimed" -> { transfers.claimed(payload); return; }
                case "transferStatus" -> { transfers.status(payload); return; }
                case "error" -> { transfers.error(requestId, payload.get("code").getAsString()); }
                default -> { }
            }
        }
        Request request = requests.remove(requestId);
        if (request == null) {
            if (type.equals("error")) OZStargate.logger().warn("Stargate relay error: " + payload);
            return;
        }
        pendingDials.remove(request.sourceGateId(), requestId);
        if (request.addresses() != null && !type.equals("addressList") && !type.equals("addressBook")) request.addresses().accept(null);
        Player player = request.playerUid() == null ? null : Server.getPlayerByUID(request.playerUid());
        try {
            switch (type) {
                case "gateRegistered" -> {
                    String gateId = payload.get("gateId").getAsString();
                    if (request.type().equals("registerExistingGate")) {
                        if (!gates.exists(gateId)) {
                            send("unregisterGate", UUID.randomUUID().toString(), Map.of("gateId", gateId), networkCode);
                            break;
                        }
                        gates.setGlobalAddress(gateId, payload.has("address")
                                ? payload.get("address").getAsString() : gateId);
                        syncMetadata(gateId);
                        syncAlias(gateId);
                        syncEntryGate();
                        if (addressBook != null) for (Player online : Server.getAllPlayers()) addressBook.sync(online);
                        break;
                    }
                    try {
                        if (request.registration() == null) sectors.saveGate(gates, gateId, request.position(), request.rotation());
                        else request.registration().save(gateId, request.position(), request.rotation());
                    }
                    catch (SQLException | RuntimeException ex) {
                        send("unregisterGate", UUID.randomUUID().toString(), Map.of("gateId", gateId), networkCode);
                        throw ex;
                    }
                    tell(player, "registered", "PH_GATE", gateId);
                    syncAlias(gateId);
                    syncEntryGate();
                }
                case "gateUnregistered" -> { gates.delete(request.gateId()); gateDeletedObserver.accept(request.gateId()); syncEntryGate(); tell(player, "unregistered", "PH_GATE", request.gateId()); }
                case "addressList" -> {
                    JsonArray list = payload.getAsJsonArray("gates");
                    List<String> ids = new ArrayList<>();
                    for (JsonElement row : list) ids.add(row.getAsJsonObject().get("gateId").getAsString());
                    if (request.addresses() != null) {
                        ids.removeAll(gates.ids());
                        ids.sort(String::compareTo);
                        request.addresses().accept(List.copyOf(ids));
                    } else tell(player, "list", "PH_GATES", gateList(player, ids));
                }
                case "addressBook" -> {
                    JsonArray list = payload.getAsJsonArray("gates");
                    List<String> ids = new ArrayList<>();
                    for (JsonElement row : list) ids.add(row.getAsString());
                    if (addressBook != null && payload.has("details")) {
                        for (JsonElement row : payload.getAsJsonArray("details")) {
                            JsonObject detail = row.getAsJsonObject();
                            cacheMetadata(detail.get("gateId").getAsString(), detail);
                            addressBook.setGateDetails(detail.get("gateId").getAsString(),
                                    detail.get("address").getAsString(),
                                    detail.has("localAddress") && !detail.get("localAddress").isJsonNull()
                                            ? detail.get("localAddress").getAsString() : null,
                                    detail.get("alias").getAsString());
                        }
                    }
                    if (request.addresses() != null) request.addresses().accept(List.copyOf(ids));
                }
                case "gateFree" -> {
                    RemoteGateState.GateState state = remoteStates.get(request.sourceGateId());
                    if (state == null || !state.state().equals("OPEN") || !state.direction().equals("OUTGOING")
                            || !state.connectionId().equals(payload.get("connectionId").getAsString())) return;
                    String targetGateId = payload.get("gateId").getAsString();
                    windows.put(targetGateId, new DialWindow(request.sourceGateId(), targetGateId,
                            payload.get("host").getAsString(), payload.get("port").getAsInt(),
                            System.currentTimeMillis() + Math.min(60_000L, payload.get("expiresInMs").getAsLong())));
                    remoteStates.setClosingAt(request.sourceGateId(), System.nanoTime()
                            + Math.min(60_000L, payload.get("expiresInMs").getAsLong()) * 1_000_000L);
                    tell(player, "dial_free", "PH_TARGET", StargatePlayerPluginSettings.streamerMode(player)
                            ? gateLabel(player, targetGateId)
                            : targetGateId + " (" + payload.get("host").getAsString() + ":" + payload.get("port").getAsInt() + ")");
                    if (request.discoverOnOpen() && addressBook != null) addressBook.discover(player, targetGateId);
                }
                case "gateBlocked" -> tell(player, "dial_blocked", "PH_GATE", request.gateId());
                case "dialFail" -> tell(player, "dial_failed", "PH_REASON", dialReason(player, payload.get("reason").getAsString()));
                case "playerTrust" -> showTrust(player, payload);
                case "error" -> {
                    String code = payload.get("code").getAsString();
                    if (request.type().equals("registerExistingGate")) {
                        OZStargate.logger().warn("Stargate relay registration failed for " + request.gateId() + ": " + code);
                        if (!Set.of("invalid_gate_address", "gate_not_owned_or_missing").contains(code))
                            plugin.executeDelayed(30f, () -> registerLocalGate(request.gateId()));
                    } else tell(player, "error", "PH_REASON", code);
                }
                default -> OZStargate.logger().warn("Unknown Stargate response: " + type);
            }
        } catch (RuntimeException | SQLException ex) {
            OZStargate.logger().error("Cannot process Stargate response " + type + ": " + ex.getMessage());
            tell(player, "error", "PH_REASON", type);
            if (request.addresses() != null) request.addresses().accept(null);
        } finally { notifyStateObservers(); }
    }

    private String dialReason(Player player, String reason) {
        if (player == null) return reason;
        return switch (reason) {
            case "incoming_priority", "source_busy", "gate_unavailable", "gate_offline", "same_server",
                    "disconnected", "timeout", "dial_sequence_required", "dial_lookup_failed" ->
                i18n.get("tc.stargate.network.reason_" + reason, player);
            default -> reason;
        };
    }

    private void handleGateState(JsonObject payload) {
        String gateId = payload.get("gateId").getAsString();
        String state = payload.get("state").getAsString();
        RemoteGateState.Transition transition = remoteStates.transition(gateId, state,
                payload.get("direction").getAsString(), payload.get("connectionId").getAsString(),
                payload.get("peerGateId").getAsString(), System.nanoTime());
        if (!transition.accepted()) return;
        if ("IDLE".equals(state)) {
            chevrons.remove(gateId); dialTimings.remove(gateId);
            windows.entrySet().removeIf(entry -> entry.getValue().sourceGateId().equals(gateId));
            if (transition.closedOpen()) {
                for (Player player : Server.getAllPlayers()) tell(player, "gate_closed", "PH_GATE", gateId);
            }
        } else if (transition.announceIncoming()) {
            StargateChat.incoming(gateId, sectors, i18n, this::gateLabel);
        }
        notifyStateObservers();
    }

    private void scheduleIncomingAnimationTick() {
        if (incomingAnimationTickQueued) return;
        incomingAnimationTickQueued = true;
        plugin.executeDelayed(.1f, () -> {
            incomingAnimationTickQueued = false;
            if (!remoteStates.hasIncoming()) return;
            dhdVisualStateObserver.run();
            visualStateObserver.run();
            scheduleIncomingAnimationTick();
        });
    }

    private void handleDialIn(JsonObject payload) {
        String gateId = payload.get("gateId").getAsString();
        String dialId = payload.get("dialId").getAsString();
        try {
            RemoteGateState.GateState state = remoteStates.get(gateId);
            var gate = gates.gate(gateId);
            if (!settings.networkEnabled || gate == null || !SectorAddress.fromWorld(gate.position()).isAccessible()
                    || state == null
                    || !state.state().equals("INCOMING") || !state.connectionId().equals(dialId)
                    || isArtificialReserved(gateId)
                    || (localDial != null && !localDial.acceptRemoteIncoming(gateId))) {
                send("gateBlocked", UUID.randomUUID().toString(), Map.of("gateId", gateId, "dialId", dialId), networkCode);
                for (Player player : Server.getAllPlayers()) if (player.isAdmin()) tell(player, "incoming_blocked", "PH_GATE", gateId);
                return;
            }
            remoteStates.startIncoming(gateId, System.nanoTime());
            notifyStateObservers();
            scheduleIncomingAnimationTick();
            send("gateFree", UUID.randomUUID().toString(), Map.of("gateId", gateId, "dialId", dialId), networkCode);
        } catch (SQLException ex) {
            OZStargate.logger().error("Gate availability check failed: " + ex.getMessage());
            send("gateBlocked", UUID.randomUUID().toString(), Map.of("gateId", gateId, "dialId", dialId), networkCode);
        }
    }

    public void register(Player player) {
        register(player, new Vector3f(player.getPosition()), new Quaternion(player.getRotation()), null);
    }

    public void register(Player player, Vector3f position, Quaternion rotation, RegistrationHandler registration) {
        try {
            SectorAddress address = SectorAddress.fromWorld(position);
            if (sectors.gateAt(address) != null || hasPendingRegistration(address)) {
                tell(player, "sector_occupied", "PH_SECTOR", address.toString());
                return;
            }
        } catch (SQLException ex) { fail(player, ex); return;
        } catch (IllegalArgumentException ex) {
            tell(player, "invalid_sector", null, null); return;
        }
        try {
            String gateId;
            do { gateId = newLocalGateId(); }
            while (gates.exists(gateId));
            if (registration == null) sectors.saveGate(gates, gateId, position, rotation);
            else registration.save(gateId, position, rotation);
            collectMetadata(gateId, position);
            tell(player, "registered_local", "PH_GATE", gateId);
            registerLocalGate(gateId);
        } catch (SQLException | RuntimeException ex) {
            OZStargate.logger().error("Cannot place local Stargate: " + ex.getMessage());
            tell(player, "error", "PH_REASON", "database");
        }
    }

    private void syncLocalGates() {
        try {
            for (String id : gates.ids()) if (isLocalGateId(id)) registerLocalGate(id);
        } catch (SQLException ex) { OZStargate.logger().error("Cannot sync local Stargates: " + ex.getMessage()); }
    }

    private void syncLegacyLocalAddresses() {
        if (!settings.networkEnabled) return;
        try {
            for (String id : gates.ids()) {
                if (isLocalGateId(id)) continue;
                syncMetadata(id);
                String localAddress = gates.localAddress(id);
                if (localAddress != null) send("setGateLocalAddress", UUID.randomUUID().toString(),
                        Map.of("gateId", id, "localAddress", localAddress), networkCode);
            }
        } catch (SQLException ex) {
            OZStargate.logger().error("Cannot sync legacy local gate addresses: " + ex.getMessage());
        }
    }

    private void registerLocalGate(String id) {
        if (!isReady() || !settings.networkEnabled || !isLocalGateId(id) || registrationPending(id)) return;
        String requestId = UUID.randomUUID().toString();
        requests.put(requestId, new Request("registerExistingGate", null, null, null, id, null, null, null, true));
        GateMetadata data = metadataSupported ? localMetadata(id) : null;
        if (!send("registerGate", requestId, GateMetadataProtocol.payload(id, data), networkCode)) {
            requests.remove(requestId);
            return;
        }
        if (data != null) sentMetadata.put(id, data);
        plugin.executeDelayed(15f, () -> {
            if (requests.remove(requestId) != null) registerLocalGate(id);
        });
    }

    private boolean registrationPending(String id) {
        return requests.values().stream().anyMatch(request ->
                request.type().equals("registerExistingGate") && id.equals(request.gateId()));
    }

    public void unregister(Player player, String gateId) {
        try {
            if (!gates.exists(gateId)) { tell(player, "not_owned", "PH_GATE", gateId); return; }
            if (gates.globalAddress(gateId) == null) {
                gates.delete(gateId);
                gateDeletedObserver.accept(gateId);
                syncEntryGate();
                tell(player, "unregistered", "PH_GATE", gateId);
                return;
            }
            if (!settings.networkEnabled) { tell(player, "global_gate_offline", null, null); return; }
            if (!ready(player)) return;
            sendRequest("unregisterGate", player, Map.of("gateId", gateId), null, null, gateId, null);
        } catch (SQLException ex) { fail(player, ex); }
    }

    public void list(Player player) {
        List<String> ids = addressBook == null ? List.of() : addressBook.knownAddresses(player);
        if (player != null && player.isConnected()) player.sendTextMessage(i18n.get("tc.stargate.network.list", player)
                .replace("PH_GATES", gateList(player, ids)));
    }

    private String gateList(Player player, List<String> ids) {
        if (ids.isEmpty()) return "-";
        return String.join(", ", ids.stream().map(id -> gateLabel(player, id)).toList());
    }

    /** Format a gate identifier or address for this viewer only. */
    public String gateLabel(Player player, String gate) {
        if (!StargatePlayerPluginSettings.streamerMode(player) || gate == null) return gate;
        String alias = gateAlias(gate);
        if (!GatePresentation.safeName(alias)) alias = addressAlias(gate);
        if (!GatePresentation.safeName(alias) && addressBook != null) alias = addressBook.aliasByGateId(gate);
        String personal = addressBook == null ? null : addressBook.personalName(player, gate);
        return GatePresentation.label(i18n, player, personal, alias);
    }

    public String gateAlias(String gateId) {
        try { return gates.alias(gateId); }
        catch (SQLException ex) { OZStargate.logger().error("Cannot read Stargate alias: " + ex.getMessage()); return null; }
    }

    public String localAddress(String gateId) {
        try {
            String address = gates.localAddress(gateId);
            return address == null ? gateId : address;
        }
        catch (SQLException ex) { OZStargate.logger().error("Cannot read local Stargate address: " + ex.getMessage()); return gateId; }
    }

    public String globalAddress(String gateId) {
        try { return gates.globalAddress(gateId); }
        catch (SQLException ex) { OZStargate.logger().error("Cannot read global Stargate address: " + ex.getMessage()); return null; }
    }

    public String addressAlias(String address) {
        try {
            String localGate = gates.gateByAddress(address);
            if (localGate != null) return gates.alias(localGate);
            return addressBook == null ? null : addressBook.aliasByAddress(address);
        } catch (SQLException ex) { OZStargate.logger().error("Cannot read Stargate address alias: " + ex.getMessage()); return null; }
    }

    public String displayAddress(String address, String mode) {
        try {
            String localGate = gates.gateByAddress(address);
            if (localGate != null) {
                String networkAddress = gates.globalAddress(localGate);
                return "NETWORK".equals(mode) && networkAddress != null ? networkAddress : gates.localAddress(localGate);
            }
            if (!"NETWORK".equals(mode) && addressBook != null) {
                String localAddress = addressBook.localByAddress(address);
                if (localAddress != null && !localAddress.isBlank()) return localAddress;
            }
            return address;
        } catch (SQLException ex) {
            OZStargate.logger().error("Cannot display Stargate address: " + ex.getMessage());
            return address;
        }
    }

    public void setGateAlias(Player player, String gateId, String alias) {
        if (player == null || !player.isAdmin()) return;
        String name = alias == null ? "" : alias.trim();
        if (gateId == null || !gateId.matches("[A-Z0-9]{16}")
                || (!name.equals("-") && !name.matches("[\\p{L}\\p{N} _.'-]{1,40}"))) {
            tell(player, "usage_alias", null, null);
            return;
        }
        try {
            if (!gates.exists(gateId)) { tell(player, "not_owned", "PH_GATE", gateId); return; }
            gates.setAlias(gateId, name.equals("-") ? null : name);
            syncAlias(gateId);
            tell(player, "alias_saved", "PH_GATE", gateId);
            notifyStateObservers();
        } catch (SQLException ex) { fail(player, ex); }
    }

    private void syncAliases() {
        try { for (String gateId : gates.ids()) syncAlias(gateId); }
        catch (SQLException ex) { OZStargate.logger().error("Cannot sync Stargate aliases: " + ex.getMessage()); }
    }

    private void syncAlias(String gateId) {
        if (!isReady()) return;
        try {
            if (gates.globalAddress(gateId) == null) return;
            String alias = gates.alias(gateId);
            send("setGateAlias", UUID.randomUUID().toString(), Map.of("gateId", gateId,
                    "alias", alias == null ? "" : alias), networkCode);
        } catch (SQLException ex) { OZStargate.logger().error("Cannot sync Stargate alias: " + ex.getMessage()); }
    }

    public void dial(Player player, String targetId, String originId) {
        dial(player, targetId, originId, true);
    }

    public void dial(Player player, String targetId, String originId, boolean discoverOnOpen) {
        if (!settings.networkEnabled) { tell(player, "travel_disabled", null, null); return; }
        if (!ready(player)) return;
        if (!dialSequenceSupported) { tell(player, "reason_dial_sequence_required", null, null); return; }
        try {
            String source = originId;
            if (source == null || source.isBlank()) {
                List<String> ids = gates.ids();
                if (ids.size() != 1) { tell(player, "choose_origin", "PH_COUNT", Integer.toString(ids.size())); return; }
                source = ids.get(0);
            }
            var gate = gates.gate(source);
            if (gate == null || !SectorAddress.fromWorld(gate.position()).isAccessible()) {
                tell(player, "not_owned", "PH_GATE", source); return;
            }
            if (gates.globalAddress(source) == null) {
                tell(player, "local_gate_only", null, null); return;
            }
            if (!gateView(source).state().equals("IDLE") || hasPendingUnregister(source)) {
                tell(player, "reason_source_busy", null, null); return;
            }
            sendRequest("dialGate", player, Map.of("gateId", targetId, "originGateId", source), null, null, targetId, source, null, null, discoverOnOpen);
        } catch (SQLException ex) { fail(player, ex); }
    }

    public void updatePlayer(Player player) {
        if (!settings.networkEnabled) return;
        if (!consented(player)) return;
        if (player == null || networkCode == null || socket == null || !socket.isConnected()) return;
        if (player.getUID() == null || player.getUID().isBlank()
                || player.getName() == null || player.getName().isBlank()) return;
        Map<String, Object> payload = new HashMap<>();
        payload.put("uid", player.getUID());
        payload.put("name", player.getName());
        payload.put("playTimeSeconds", Math.max(0, player.getTotalPlayTime()));
        String group = player.getPermissionGroup();
        payload.put("permissionGroup", group == null || group.isBlank() ? null : group);
        if (!send("updatePlayer", UUID.randomUUID().toString(), payload, networkCode)) {
            OZStargate.logger().warn("Cannot update player observation while relay is unavailable");
        }
        if (addressBook != null) addressBook.sync(player);
    }

    public void trust(Player player, String uid) {
        if (!settings.networkEnabled) { tell(player, "travel_disabled", null, null); return; }
        if (ready(player)) sendRequest("playerTrust", player, Map.of("uid", uid), null, null, null, null);
    }

    private void showTrust(Player player, JsonObject payload) {
        if (player == null) return;
        JsonArray observations = payload.getAsJsonArray("observations");
        String uid = payload.get("uid").getAsString();
        if (observations == null || observations.isEmpty()) {
            tell(player, "trust_empty", "PH_UID", uid);
            return;
        }
        tell(player, "trust_header", "PH_UID", uid);
        for (JsonElement element : observations) {
            JsonObject row = element.getAsJsonObject();
            String group = row.get("permissionGroup").isJsonNull() ? "-" : row.get("permissionGroup").getAsString();
            StargateChat.debug(player, i18n.get("tc.stargate.network.trust_row", player)
                    .replace("PH_SERVER", row.get("serverId").getAsString())
                    .replace("PH_SECONDS", row.get("playTimeSeconds").getAsString())
                    .replace("PH_GROUP", group));
        }
    }

    private void sendRequest(String type, Player player, Map<String, Object> payload, Vector3f position, Quaternion rotation,
            String gateId, String sourceGateId) {
        sendRequest(type, player, payload, position, rotation, gateId, sourceGateId, null);
    }

    private void sendRequest(String type, Player player, Map<String, Object> payload, Vector3f position, Quaternion rotation,
            String gateId, String sourceGateId, Consumer<List<String>> addresses) {
        sendRequest(type, player, payload, position, rotation, gateId, sourceGateId, addresses, null);
    }

    private void sendRequest(String type, Player player, Map<String, Object> payload, Vector3f position, Quaternion rotation,
            String gateId, String sourceGateId, Consumer<List<String>> addresses, RegistrationHandler registration) {
        sendRequest(type, player, payload, position, rotation, gateId, sourceGateId, addresses, registration, true);
    }

    private void sendRequest(String type, Player player, Map<String, Object> payload, Vector3f position, Quaternion rotation,
            String gateId, String sourceGateId, Consumer<List<String>> addresses, RegistrationHandler registration,
            boolean discoverOnOpen) {
        if (player != null && !consented(player)) {
            tell(player, "travel_disabled", null, null);
            return;
        }
        String requestId = UUID.randomUUID().toString();
        Request request = new Request(type, player == null ? null : player.getUID(), position, rotation,
                gateId, sourceGateId, addresses, registration, discoverOnOpen);
        requests.put(requestId, request);
        if (type.equals("dialGate")) { pendingDials.put(sourceGateId, requestId); notifyStateObservers(); }
        if (!send(type, requestId, payload, networkCode)) {
            requests.remove(requestId); pendingDials.remove(sourceGateId, requestId);
            if (addresses != null) addresses.accept(null);
            notifyStateObservers(); tell(player, "offline", null, null); return;
        }
        // Seven 7s steps plus the target's 10s reply budget need a little network margin.
        plugin.executeDelayed(type.equals("dialGate") ? 90f : 15f, () -> {
            if (requests.remove(requestId) != null) {
                pendingDials.remove(sourceGateId, requestId);
                if (addresses != null) addresses.accept(null);
                notifyStateObservers();
                if (request.playerUid() == null) OZStargate.logger().warn("Stargate system request timed out: " + type);
                else tell(Server.getPlayerByUID(request.playerUid()), "timeout", null, null);
            }
        });
    }

    private boolean send(String type, String requestId, Map<String, ?> payload, String code) {
        Map<String, Object> envelope = new HashMap<>();
        envelope.put("v", 1);
        envelope.put("type", type);
        envelope.put("requestId", requestId);
        if (code != null) envelope.put("networkCode", code);
        envelope.put("payload", payload);
        return socket != null && socket.send(gson.toJson(envelope));
    }

    private boolean ready(Player player) {
        if (player != null && !consented(player)) {
            tell(player, "travel_disabled", null, null);
            return false;
        }
        if (networkCode != null && socket != null && socket.isConnected()) return true;
        tell(player, hostMissing ? "host_missing" : "offline", null, null);
        return false;
    }

    private static boolean consented(Player player) {
        return de.omegazirkel.risingworld.tools.ExternalDataConsent.isGranted(
                player, de.omegazirkel.risingworld.tools.ExternalDataConsent.Purpose.STARGATE);
    }

    static String newLocalGateId() {
        return LOCAL_PREFIX + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
    }

    static boolean isLocalGateId(String value) {
        return value != null && value.matches("LOCAL[0-9A-F]{11}");
    }

    static boolean isPublicIpv4(String value) {
        if (value == null || !value.matches("[0-9.]+")) return false;
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) return false;
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3 || Integer.parseInt(part) > 255) return false;
        }
        try {
            InetAddress address = InetAddress.getByName(value);
            byte[] bytes = address.getAddress();
            int first = bytes.length == 4 ? bytes[0] & 0xff : -1;
            int second = bytes.length == 4 ? bytes[1] & 0xff : -1;
            return address instanceof Inet4Address && first > 0 && first < 224
                    && !(first == 100 && second >= 64 && second <= 127)
                    && !address.isAnyLocalAddress()
                    && !address.isLoopbackAddress() && !address.isSiteLocalAddress()
                    && !address.isLinkLocalAddress() && !address.isMulticastAddress();
        } catch (UnknownHostException ex) { return false; }
    }

    private void fail(Player player, SQLException ex) {
        OZStargate.logger().error("Stargate database error: " + ex.getMessage());
        tell(player, "error", "PH_REASON", "database");
    }

    private void tell(Player player, String key, String variable, String replacement) {
        if (player == null) return;
        String text = i18n.get("tc.stargate.network." + key, player);
        if ("PH_GATE".equals(variable)) replacement = gateLabel(player, replacement);
        if ("PH_SECTOR".equals(variable) && StargatePlayerPluginSettings.streamerMode(player))
            replacement = GatePresentation.label(i18n, player, null, null);
        if (variable != null) text = text.replace(variable, replacement == null ? "" : replacement);
        StargateChat.debug(player, text);
    }
}
