package de.omegazirkel.risingworld.stargate.dhd;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

import de.omegazirkel.risingworld.OZStargate;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient;
import de.omegazirkel.risingworld.stargate.addressbook.AddressBookService;
import de.omegazirkel.risingworld.stargate.discovery.DiscoveryService;
import de.omegazirkel.risingworld.stargate.network.LocalGateStore;
import de.omegazirkel.risingworld.stargate.sector.LocalDialService;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;
import de.omegazirkel.risingworld.stargate.ui.StargateChat;
import de.omegazirkel.risingworld.stargate.ui.StargatePlayerPluginSettings;
import de.omegazirkel.risingworld.stargate.ui.GatePresentation;
import de.omegazirkel.risingworld.tools.I18n;
import net.risingworld.api.Server;
import net.risingworld.api.World;
import net.risingworld.api.events.player.PlayerObjectInteractionEvent;
import net.risingworld.api.objects.Player;
import net.risingworld.api.objects.world.ObjectElement;
import net.risingworld.api.ui.UITarget;
import net.risingworld.api.ui.MessageBoxButtons;
import net.risingworld.api.utils.Vector3f;

/** Console linking and UI workflow. All methods run on the game thread. */
public final class DhdService {
    private record Selection(String gateId, long expiresAt) { }
    static final class Session {
        final Player player;
        final String uid;
        final DhdStore.Binding binding;
        final String gateId;
        final long openedAtNanos = System.nanoTime();
        DhdOverlay overlay;
        List<String> addresses = List.of();
        Map<String, String> aliases = Map.of();
        Map<String, String> personalNames = Map.of();
        Set<String> localAddresses = Set.of();
        Set<String> restrictedAddresses = Set.of();
        Set<String> sharedOnly = Set.of();
        Set<String> sharedOwn = Set.of();
        String selected;
        int page;
        boolean loading;
        boolean failed;
        boolean startGate;
        boolean entryGate;
        boolean showNetwork;
        String search = "";
        Session(Player player, DhdStore.Binding binding, String gateId) {
            this.player = player; this.uid = player.getUID(); this.binding = binding; this.gateId = gateId;
            this.showNetwork = StargatePlayerPluginSettings.showNetworkGates(player);
        }
    }
    static List<String> visibleAddresses(Session session) {
        return DhdAddressFilter.visible(session.addresses, session.aliases, session.personalNames,
                session.localAddresses, session.showNetwork, session.search,
                !StargatePlayerPluginSettings.streamerMode(session.player));
    }
    private final DhdStore store;
    private final OZStargate plugin;
    private final LocalGateStore gates;
    private final GateNetworkClient network;
    private final LocalDialService localDial;
    private final I18n i18n;
    private final Map<String, Selection> selections = new HashMap<>();
    private final Map<String, Session> sessions = new HashMap<>();
    private final Map<String, Object> inputDialogs = new HashMap<>();
    private final Set<String> reopening = new java.util.HashSet<>();
    private BiPredicate<Player, String> modelValidator = (player, gateId) -> false;
    private DiscoveryService discovery;
    private AddressBookService addressBook;

    public DhdService(OZStargate plugin, DhdStore store, LocalGateStore gates, GateNetworkClient network,
            LocalDialService localDial, I18n i18n) {
        this.plugin = plugin; this.store = store; this.gates = gates; this.network = network; this.localDial = localDial; this.i18n = i18n;
        network.setStateObserver(this::updateViews);
    }

    public void setModelValidator(BiPredicate<Player, String> validator) { modelValidator = validator; }
    public void setDiscovery(DiscoveryService discovery) { this.discovery = discovery; }
    public void setAddressBook(AddressBookService addressBook) { this.addressBook = addressBook; }

    public void command(Player player, String command, String gateId) {
        if (!player.isAdmin()) { StargateChat.debug(player, i18n.get("tc.stargate.inventory.admin_only", player)); return; }
        try {
            if (command.equals("canceldhd")) { selections.remove(player.getUID()); tell(player, "cancelled"); return; }
            if (command.equals("binddhd") && (gateId == null || !gates.exists(gateId))) { tell(player, "usage_bind"); return; }
            selections.put(player.getUID(), new Selection(command.equals("binddhd") ? gateId : null, System.currentTimeMillis() + 60000));
            tell(player, command.equals("binddhd") ? "select_bind" : "select_unbind");
        } catch (SQLException ex) { databaseError(player, ex); }
    }

    public void interact(PlayerObjectInteractionEvent event) {
        // Respect protection plugins and other handlers which already refused this interaction.
        if (event.isCancelled()) return;
        Player player = event.getPlayer();
        ObjectElement object = event.getObject();
        if (object == null || !object.isValid()) return;
        DhdStore.ObjectKey key = new DhdStore.ObjectKey(event.getGlobalID(), event.getChunkPositionX(), event.getChunkPositionY(), event.getChunkPositionZ());
        try {
            Selection selection = selections.remove(player.getUID());
            if (selection != null) {
                event.setCancelled(true);
                if (!player.isAdmin()) { StargateChat.debug(player, i18n.get("tc.stargate.inventory.admin_only", player)); return; }
                if (selection.expiresAt() < System.currentTimeMillis()) { tell(player, "expired"); return; }
                if (!near(player.getPosition(), object.getWorldPosition(), 4)) { tell(player, "unavailable"); return; }
                if (selection.gateId() == null) {
                    tell(player, store.unbind(key) ? "unbound" : "not_bound");
                } else {
                    LocalGateStore.Gate gate = gates.gate(selection.gateId());
                    if (gate == null || !near(gate.position(), object.getWorldPosition(), 16)) { tell(player, "near_gate"); return; }
                    boolean bound = store.bind(new DhdStore.Binding(key, object.getCreationDate(), object.getTypeID(), selection.gateId()));
                    tell(player, bound ? "bound" : "already_bound");
                }
                updateViews();
                return;
            }
            DhdStore.Binding binding = store.find(key);
            if (binding == null) return;
            event.setCancelled(true);
            if (!matches(binding, object) || !near(player.getPosition(), object.getWorldPosition(), 4) || !gates.exists(binding.gateId())) {
                tell(player, "unavailable"); return;
            }
            open(player, binding.gateId(), binding);
        } catch (SQLException ex) { event.setCancelled(true); databaseError(player, ex); }
    }

    /** Called only after the model service verifies an active placed model and proximity. */
    public void openModel(Player player, String gateId) {
        if (!modelValidator.test(player, gateId)) return;
        try {
            if (gates.exists(gateId)) open(player, gateId, null);
        } catch (SQLException ex) { databaseError(player, ex); }
    }

    private void open(Player player, String gateId, DhdStore.Binding binding) {
        String uid = player.getUID();
        if (reopening.contains(uid)) return;
        Session previous = sessions.get(uid);
        if (previous != null) {
            // A click can deliver duplicate interactions. Esc can also close the client
            // modal without invoking our X callback, leaving the server session behind.
            if (previous.gateId.equals(gateId)
                    && System.nanoTime() - previous.openedAtNanos < 500_000_000L) return;
            close(previous);
            reopening.add(uid);
            // closeAllActiveUIWindows reaches the client asynchronously.
            plugin.executeDelayed(.2f, () -> {
                reopening.remove(uid);
                if (!player.isConnected()) return;
                try {
                    if (gates.exists(gateId) && (binding != null || modelValidator.test(player, gateId)))
                        open(player, gateId, binding);
                } catch (SQLException ex) { databaseError(player, ex); }
            });
            return;
        }
        Session session = new Session(player, binding, gateId);
        try { session.startGate = gates.isStartGate(gateId); session.entryGate = gateId.equals(gates.entryGate()); }
        catch (SQLException ex) { databaseError(player, ex); return; }
        session.overlay = new DhdOverlay(session, this, network, i18n);
        sessions.put(uid, session);
        player.addUIElement(session.overlay, UITarget.Modal);
        refresh(session);
    }

    void refresh(Session session) {
        if (!valid(session) || session.loading) return;
        session.loading = true; session.failed = false;
        session.addresses = List.of();
        session.sharedOnly = Set.of();
        session.sharedOwn = Set.of();
        session.overlay.update();
        try {
            Set<String> local = new java.util.HashSet<>();
            Set<String> restricted = new java.util.HashSet<>();
            int maxSector = Server.getMaxSector();
            for (String id : gates.ids()) {
                String address = network.localAddress(id);
                local.add(address);
                if (maxSector < 0) continue;
                var gate = gates.gate(id);
                if (gate == null || SectorAddress.fromWorld(gate.position()).isWithinLimit(maxSector)) continue;
                restricted.add(address);
                String global = gates.globalAddress(id);
                if (global != null) restricted.add(global);
            }
            session.localAddresses = Set.copyOf(local);
            session.restrictedAddresses = Set.copyOf(restricted);
        }
        catch (SQLException ex) { session.loading = false; databaseError(session.player, ex); return; }
        if (addressBook != null && network.isReady()) {
            addressBook.sync(session.player, current -> showAddresses(session, current));
        } else showAddresses(session, false);
    }

    private void showAddresses(Session session, boolean current) {
        network.requestAddresses(session.player, addresses -> {
            if (sessions.get(session.uid) != session) return;
            session.loading = false;
            session.failed = addresses == null && (addressBook == null || addressBook.knownAddresses(session.player).isEmpty());
            String ownLocal = network.localAddress(session.gateId);
            String ownGlobal = network.globalAddress(session.gateId);
            Set<String> personallyKnown = addressBook == null ? Set.of() : Set.copyOf(addressBook.knownAddresses(session.player));
            Set<String> shared = addressBook == null ? Set.of() : Set.copyOf(addressBook.sharedFromFaction(session.player));
            session.sharedOnly = shared;
            session.addresses = java.util.stream.Stream.concat(
                    addresses == null ? (addressBook == null ? java.util.stream.Stream.<String>empty()
                            : addressBook.knownAddresses(session.player).stream()) : addresses.stream(), shared.stream())
                    .filter(id -> !id.equals(ownLocal) && !id.equals(ownGlobal)).distinct().sorted().toList();
            Map<String, String> aliases = new HashMap<>();
            Map<String, String> personalNames = new HashMap<>();
            Set<String> sharedOwn = new java.util.HashSet<>();
            for (String address : session.addresses) {
                String alias = network.addressAlias(address);
                if (alias != null && !alias.isBlank()) aliases.put(address, alias);
                if (personallyKnown.contains(address) && addressBook != null) {
                    String personal = addressBook.personalName(session.player, address);
                    if (personal != null && !personal.isBlank()) personalNames.put(address, personal);
                    if (addressBook.sharedOwn(session.player, address)) sharedOwn.add(address);
                }
            }
            session.aliases = Map.copyOf(aliases);
            session.personalNames = Map.copyOf(personalNames);
            session.sharedOwn = Set.copyOf(sharedOwn);
            if (session.selected != null && !visibleAddresses(session).contains(session.selected)) session.selected = null;
            session.page = Math.min(session.page, Math.max(0, (visibleAddresses(session).size() - 1) / DhdOverlay.PAGE_SIZE));
            session.overlay.update();
        });
    }

    void refreshFromRelay(Session session) {
        if (!valid(session) || session.loading) return;
        refresh(session);
    }

    void select(Session session, int slot) {
        if (!valid(session) || session.loading) return;
        int index = session.page * DhdOverlay.PAGE_SIZE + slot;
        List<String> visible = visibleAddresses(session);
        if (index < visible.size()) session.selected = visible.get(index);
        session.overlay.update();
    }

    void toggleShare(Session session) {
        if (!valid(session) || addressBook == null || session.selected == null || addressBook.allShared(session.player)) return;
        addressBook.toggleShare(session.player, session.selected);
        refresh(session);
    }

    void toggleAll(Session session) {
        if (!valid(session) || addressBook == null) return;
        addressBook.toggleAll(session.player);
        refresh(session);
    }

    boolean canShare(Session session) {
        return addressBook != null && addressBook.hasFaction(session.player) && session.selected != null
                && session.localAddresses.contains(session.selected)
                && addressBook.knownAddresses(session.player).contains(session.selected)
                && !addressBook.allShared(session.player);
    }

    boolean allShared(Session session) { return addressBook != null && addressBook.allShared(session.player); }
    boolean hasFaction(Session session) { return addressBook != null && addressBook.hasFaction(session.player); }

    void editPersonalName(Session session) {
        if (!valid(session) || addressBook == null || session.selected == null
                || !addressBook.knownAddresses(session.player).contains(session.selected)) return;
        Player player = session.player;
        String source = session.gateId, selected = session.selected;
        String current = addressBook.personalName(player, selected);
        close(session);
        plugin.executeDelayed(.1f, () -> {
            if (!player.isConnected()) return;
            showInputDialog(player, i18n.get("tc.stargate.dhd.personal_name_title", player),
                    i18n.get("tc.stargate.dhd.personal_name_prompt", player), safePrefill(player, current),
                    answer -> {
                        if (!player.isConnected() || answer == null) return;
                        try {
                            if (!gates.exists(source) || !nearSource(player, session)) { tell(player, "unavailable"); return; }
                            String name = answer.trim();
                            if (name.length() > 40) name = name.substring(0, 40);
                            addressBook.setPersonalName(player, selected, name);
                            plugin.executeDelayed(.1f, () -> { if (player.isConnected()) open(player, source, session.binding); });
                        } catch (SQLException ex) { databaseError(player, ex); }
                    });
        });
    }

    void page(Session session, int delta) {
        if (!valid(session) || session.loading) return;
        session.page = Math.max(0, Math.min(Math.max(0, (visibleAddresses(session).size() - 1) / DhdOverlay.PAGE_SIZE), session.page + delta));
        session.overlay.update();
    }

    void toggleNetwork(Session session) {
        if (!valid(session)) return;
        session.showNetwork = !session.showNetwork;
        StargatePlayerPluginSettings.setShowNetworkGates(session.player, session.showNetwork);
        session.page = 0;
        if (session.selected != null && !visibleAddresses(session).contains(session.selected)) session.selected = null;
        session.overlay.update();
    }

    void search(Session session) {
        if (!valid(session)) return;
        Player player = session.player;
        String previous = session.search;
        close(session);
        plugin.executeDelayed(.1f, () -> {
            if (!player.isConnected()) return;
            String prompt = StargatePlayerPluginSettings.streamerMode(player)
                    ? "tc.stargate.streamer.search_prompt" : "tc.stargate.dhd.search_prompt";
            showInputDialog(player, i18n.get("tc.stargate.dhd.search_title", player),
                    i18n.get(prompt, player), safePrefill(player, previous),
                    answer -> {
                        if (!player.isConnected() || answer == null) return;
                        try {
                            if (!gates.exists(session.gateId) || !nearSource(player, session)) return;
                            open(player, session.gateId, session.binding);
                            Session reopened = sessions.get(session.uid);
                            if (reopened == null) return;
                            reopened.showNetwork = session.showNetwork;
                            reopened.search = answer.trim();
                            reopened.page = 0;
                            if (reopened.selected != null && !visibleAddresses(reopened).contains(reopened.selected)) reopened.selected = null;
                            reopened.overlay.update();
                        } catch (SQLException ex) { databaseError(player, ex); }
                    });
        });
    }

    void dial(Session session) {
        if (!valid(session) || session.loading || session.selected == null || !visibleAddresses(session).contains(session.selected)) return;
        if (session.restrictedAddresses.contains(session.selected)) return;
        if (!network.gateView(session.gateId).state().equals("IDLE")) return;
        dialAddress(session.player, session.gateId, session.selected);
        session.overlay.update();
    }

    void discover(Session session) {
        if (discovery == null || !valid(session) || session.loading) return;
        if (!network.gateView(session.gateId).ready()
                || !network.gateView(session.gateId).state().equals("IDLE")) return;
        discovery.attempt(session.player, session.gateId);
    }

    boolean hasDiscoveryTargets(Session session) {
        try { return discovery != null && discovery.hasAvailable(session.player, session.gateId); }
        catch (SQLException ex) {
            OZStargate.logger().warn("Cannot read Stargate discovery availability: " + ex.getMessage());
            return false;
        }
    }

    public void discoveryAvailabilityChanged() {
        for (Session session : new ArrayList<>(sessions.values()))
            if (valid(session)) session.overlay.updateDiscovery();
    }

    void manual(Session session) {
        if (!valid(session) || StargatePlayerPluginSettings.streamerMode(session.player)) return;
        Player player = session.player;
        String source = session.gateId;
        close(session);
        plugin.executeDelayed(.1f, () -> {
            if (!player.isConnected()) return;
            if (StargatePlayerPluginSettings.streamerMode(player)) return;
            showInputDialog(player, i18n.get("tc.stargate.dhd.manual_title", player),
                    i18n.get("tc.stargate.dhd.manual_prompt", player), "", answer -> {
                        if (!player.isConnected() || answer == null || answer.isBlank()
                                || StargatePlayerPluginSettings.streamerMode(player)) return;
                        String target = answer.trim().toUpperCase(Locale.ROOT);
                        if (!target.matches("[A-Z0-9]{16}") || target.equals(network.localAddress(source))
                                || target.equals(network.globalAddress(source))) {
                            player.sendTextMessage(i18n.get("tc.stargate.dhd.manual_invalid", player)); return;
                        }
                        try {
                            if (!gates.exists(source) || !nearSource(player, session)) { player.sendTextMessage(i18n.get("tc.stargate.dhd.unavailable", player)); return; }
                            dialAddress(player, source, target);
                        } catch (SQLException ex) { databaseError(player, ex); }
                    });
        });
    }

    void editAlias(Session session) {
        if (!valid(session) || !session.player.isAdmin()) return;
        Player player = session.player;
        String source = session.gateId;
        String current = network.gateAlias(source);
        close(session);
        plugin.executeDelayed(.1f, () -> {
            if (!player.isConnected()) return;
            showInputDialog(player, i18n.get("tc.stargate.dhd.alias_title", player),
                    i18n.get("tc.stargate.dhd.alias_prompt", player), safePrefill(player, current),
                    answer -> {
                        if (!player.isConnected() || answer == null) return;
                        try {
                            if (!gates.exists(source) || !nearSource(player, session)) {
                                tell(player, "unavailable"); return;
                            }
                            network.setGateAlias(player, source, answer.isBlank() ? "-" : answer);
                            plugin.executeDelayed(.1f, () -> {
                                if (player.isConnected()) open(player, source, session.binding);
                            });
                        } catch (SQLException ex) { databaseError(player, ex); }
                    });
        });
    }

    boolean isEntryAddress(String address) {
        return addressBook != null && addressBook.isEntryAddress(address);
    }

    void selectEntryGate(Session session) {
        if (!valid(session) || !session.player.isAdmin() || session.entryGate) return;
        Player player = session.player;
        String gateId = session.gateId;
        close(session);
        plugin.executeDelayed(.1f, () -> {
            if (!player.isConnected()) return;
            player.showMessageBox(MessageBoxButtons.Yes_No,
                    i18n.get("tc.stargate.dhd.entry_gate_title", player),
                    i18n.get("tc.stargate.dhd.entry_gate_confirm", player), 0,
                    answer -> plugin.enqueue(() -> {
                        if (!player.isConnected() || !player.isAdmin() || answer != 0) return;
                        try {
                            if (!gates.exists(gateId) || !nearSource(player, session)) { tell(player, "unavailable"); return; }
                            gates.setEntryGate(gateId);
                            network.syncEntryGate();
                            addressesChanged();
                            plugin.executeDelayed(.1f, () -> { if (player.isConnected()) open(player, gateId, session.binding); });
                        } catch (SQLException ex) { databaseError(player, ex); }
                    }));
        });
    }

    void toggleStartGate(Session session) {
        if (!valid(session) || !session.player.isAdmin()) return;
        Player player = session.player;
        String gateId = session.gateId;
        boolean next = !session.startGate;
        AtomicBoolean handled = new AtomicBoolean();
        close(session);
        plugin.executeDelayed(.1f, () -> {
            if (!player.isConnected()) return;
            player.showMessageBox(MessageBoxButtons.Yes_No,
                    i18n.get("tc.stargate.dhd.start_gate_title", player),
                    i18n.get(next ? "tc.stargate.dhd.start_gate_enable" : "tc.stargate.dhd.start_gate_disable", player),
                    0, answer -> plugin.enqueue(() -> {
                        if (!handled.compareAndSet(false, true) || !player.isConnected() || answer != 0) return;
                        try {
                            if (!gates.exists(gateId) || !nearSource(player, session)) { tell(player, "unavailable"); return; }
                            gates.setStartGate(gateId, next);
                            plugin.executeDelayed(.1f, () -> { if (player.isConnected()) open(player, gateId, session.binding); });
                        } catch (SQLException ex) { databaseError(player, ex); }
                    }));
        });
    }

    private boolean nearSource(Player player, Session session) throws SQLException {
        if (session.binding == null) return modelValidator.test(player, session.gateId);
        DhdStore.ObjectKey key = session.binding.object();
        ObjectElement object = World.getObject(key.id(), key.x(), key.y(), key.z());
        return matches(session.binding, object) && near(player.getPosition(), object.getWorldPosition(), 4)
                && session.binding.equals(store.find(key));
    }

    private void dialAddress(Player player, String source, String target) {
        try {
            String localTarget = gates.gateByAddress(target);
            if (localTarget != null && localDial.isLocal(localTarget)) localDial.dial(player, source, localTarget);
            else network.dial(player, target, source);
        } catch (SQLException ex) { databaseError(player, ex); }
    }

    private static String safePrefill(Player player, String value) {
        if (value == null || (StargatePlayerPluginSettings.streamerMode(player) && !GatePresentation.safeName(value)))
            return "";
        return value;
    }

    private void showInputDialog(Player player, String title, String prompt, String value, Consumer<String> onAnswer) {
        String uid = player.getUID();
        Object dialog = new Object();
        inputDialogs.put(uid, dialog);
        try {
            player.showInputMessageBox(title, prompt, value, answer -> plugin.enqueue(() -> {
                if (inputDialogs.remove(uid, dialog)) onAnswer.accept(answer);
            }));
        } catch (RuntimeException failure) {
            inputDialogs.remove(uid, dialog);
            throw failure;
        }
    }

    public void streamerModeChanged(Player player) {
        if (inputDialogs.remove(player.getUID()) != null && player.isConnected()) {
            player.closeAllActiveUIWindows();
        }
        Session session = sessions.get(player.getUID());
        if (session == null) return;
        session.search = "";
        session.page = 0;
        session.overlay.update();
    }

    public void addressesChanged() {
        for (Session session : new java.util.ArrayList<>(sessions.values())) refresh(session);
    }

    private boolean valid(Session session) {
        if (sessions.get(session.uid) != session) return false;
        try {
            if (session.binding == null) {
                if (session.player.isConnected() && modelValidator.test(session.player, session.gateId)
                        && gates.exists(session.gateId)) return true;
                close(session);
                if (session.player.isConnected()) tell(session.player, "unavailable");
                return false;
            }
            DhdStore.ObjectKey key = session.binding.object();
            ObjectElement object = World.getObject(key.id(), key.x(), key.y(), key.z());
            if (session.player.isConnected() && matches(session.binding, object)
                    && near(session.player.getPosition(), object.getWorldPosition(), 4)
                    && session.binding.equals(store.find(key)) && gates.exists(session.binding.gateId())) return true;
            close(session);
            if (session.player.isConnected()) tell(session.player, "unavailable");
        } catch (SQLException ex) { close(session); databaseError(session.player, ex); }
        return false;
    }

    private void updateViews() {
        for (Session session : new ArrayList<>(sessions.values())) if (valid(session)) session.overlay.update();
    }

    void close(Session session) {
        if (!sessions.remove(session.uid, session)) return;
        if (session.player.isConnected()) session.overlay.dismiss();
    }

    public void disconnect(Player player) {
        String uid = player.getUID();
        sessions.remove(uid); selections.remove(uid); reopening.remove(uid); inputDialogs.remove(uid);
        if (discovery != null) discovery.disconnect(player.getUID());
    }

    public void close() {
        for (Session session : new ArrayList<>(sessions.values())) close(session);
        selections.clear(); reopening.clear(); inputDialogs.clear(); network.setStateObserver(() -> { });
    }

    private static boolean matches(DhdStore.Binding binding, ObjectElement object) {
        return object != null && object.isValid() && object.getCreationDate() == binding.createdAt() && object.getTypeID() == binding.type();
    }

    private static boolean near(Vector3f a, Vector3f b, float distance) {
        float x = a.x - b.x, y = a.y - b.y, z = a.z - b.z;
        return x * x + y * y + z * z <= distance * distance;
    }

    private void tell(Player player, String key) { StargateChat.debug(player, i18n.get("tc.stargate.dhd." + key, player)); }
    private void databaseError(Player player, SQLException error) {
        OZStargate.logger().error("DHD database failure: " + error.getMessage());
        if (player.isConnected()) tell(player, "database_error");
    }
}
