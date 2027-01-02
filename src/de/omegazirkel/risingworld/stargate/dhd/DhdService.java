package de.omegazirkel.risingworld.stargate.dhd;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
        DhdPanel overlay;
        String manualTarget;
        String own;
        String spawnAddress;
        Set<String> shareable = Set.of();
        Set<String> known = Set.of();
        boolean ticking;
        long cooldown;
        long revision;
        Integer faction;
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
        boolean allLocal;
        Set<String> adminOnly = Set.of();
        String search = "";
        Session(Player player, DhdStore.Binding binding, String gateId) {
            this.player = player; this.uid = player.getUID(); this.binding = binding; this.gateId = gateId;
            this.showNetwork = StargatePlayerPluginSettings.showNetworkGates(player);
        }
    }
    static List<String> visibleAddresses(Session session) {
        if (session.overlay instanceof SectorOverlay) return session.addresses;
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
        network.setMetadataObserver(this::addressesChanged);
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
        session.own = network.localAddress(gateId);
        session.overlay = StargatePlayerPluginSettings.legacyDhd(player)
                ? new DhdOverlay(session, this, network, i18n)
                : new SectorOverlay(session, this, network, i18n);
        sessions.put(uid, session);
        player.addUIElement(session.overlay, UITarget.Modal);
        refresh(session);
        countdown(session);
    }

    void refresh(Session session) {
        if (!valid(session) || session.loading) return;
        session.loading = true; session.failed = false;
        session.overlay.update();
        try {
            session.startGate = gates.isStartGate(session.gateId);
            session.entryGate = session.gateId.equals(gates.entryGate());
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
            addressBook.sync(session.player, current -> showAddresses(session));
        } else showAddresses(session);
    }

    private void showAddresses(Session session) {
        network.requestAddresses(session.player, addresses -> {
            if (sessions.get(session.uid) != session) return;
            session.loading = false;
            session.failed = addresses == null && (addressBook == null || addressBook.knownAddresses(session.player).isEmpty());
            String ownLocal = network.localAddress(session.gateId);
            String ownGlobal = network.globalAddress(session.gateId);
            Set<String> book = addresses != null ? Set.copyOf(addresses)
                    : addressBook == null ? Set.of() : Set.copyOf(addressBook.knownAddresses(session.player));
            Set<String> shared = addressBook == null ? Set.of() : Set.copyOf(addressBook.sharedFromFaction(session.player));
            var spawn = addressBook == null ? null : addressBook.spawnGate(session.uid);
            session.spawnAddress = spawn == null ? null : network.localAddress(spawn.id());
            session.sharedOnly = shared;
            session.allLocal = StargatePlayerPluginSettings.showAllLocal(session.player);
            var extra = new java.util.HashSet<String>();
            boolean admin = session.player.isAdmin();
            for (String address : session.localAddresses) {
                if (GateVisibility.resolve(book.contains(address), shared.contains(address), true, admin,
                        session.allLocal) == GateVisibility.ADMIN) extra.add(address);
            }
            session.adminOnly = Set.copyOf(extra);
            session.addresses = java.util.stream.Stream.concat(
                    java.util.stream.Stream.concat(book.stream(), shared.stream()), extra.stream())
                    .filter(id -> !id.equals(ownLocal) && !id.equals(ownGlobal)).distinct().sorted().toList();
            Map<String, String> aliases = new HashMap<>();
            for (String address : session.addresses) {
                String alias = network.addressAlias(address);
                if (alias != null && !alias.isBlank()) aliases.put(address, alias);
            }
            String ownAlias = network.gateAlias(session.gateId);
            if (ownAlias != null && !ownAlias.isBlank()) aliases.put(ownLocal, ownAlias);
            session.aliases = Map.copyOf(aliases);
            session.known = book;
            if (addressBook != null) {
                session.faction = addressBook.factionId(session.player);
                var details = addressBook.dhdDetails(session.player, book);
                session.personalNames = details.names();
                session.sharedOwn = details.shared();
                session.shareable = details.shareable();
            }
            if (session.selected != null && !session.selected.equals(session.manualTarget)
                    && !visibleAddresses(session).contains(session.selected)) session.selected = null;
            session.page = Math.min(session.page, Math.max(0, (visibleAddresses(session).size() - 1) / DhdOverlay.PAGE_SIZE));
            session.revision++;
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
        if (index < visible.size()) select(session, visible.get(index));
    }

    void select(Session session, String address) {
        if (!valid(session) || session.loading || !session.addresses.contains(address)) return;
        session.manualTarget = null;
        session.selected = address;
        session.overlay.update();
    }

    void toggleShare(Session session) {
        if (!valid(session) || !canShare(session)) return;
        addressBook.toggleShare(session.player, session.selected);
    }

    void toggleAll(Session session) {
        if (!valid(session) || addressBook == null) return;
        addressBook.toggleAll(session.player);
    }

    boolean canShare(Session session) {
        return addressBook != null && addressBook.hasFaction(session.player) && session.selected != null
                && session.shareable.contains(session.selected)
                && (!session.localAddresses.contains(session.selected) || !addressBook.allShared(session.player));
    }

    boolean allShared(Session session) { return addressBook != null && addressBook.allShared(session.player); }
    boolean hasFaction(Session session) { return addressBook != null && addressBook.hasFaction(session.player); }

    public void checkFaction(Player player) {
        Session session = sessions.get(player.getUID());
        if (session == null || session.loading) return;
        if ((session.allLocal != StargatePlayerPluginSettings.showAllLocal(player)
                || !java.util.Objects.equals(session.faction, addressBook.factionId(player))) && valid(session))
            showAddresses(session);
    }

    void shareWorld(Session session, List<String> addresses, boolean local, boolean revoke) {
        if (!valid(session) || session.loading || addressBook == null) return;
        if (session.faction == null || !session.faction.equals(addressBook.factionId(session.player))) {
            checkFaction(session.player);
            return;
        }
        int count = addressBook.shareWorld(session.player, addresses, local, revoke);
        String result = count < 0 ? "share_error" : revoke ? "unshare_result" : "share_result";
        session.player.sendTextMessage(text(session, result).replace("PH_COUNT", Integer.toString(count)));
        if (count < 0) showAddresses(session);
    }

    String label(Session session, String address) {
        String personal = session.personalNames.get(address);
        String alias = session.aliases.get(address);
        if (StargatePlayerPluginSettings.streamerMode(session.player))
            return GatePresentation.label(i18n, session.player, personal, alias);
        return personal != null ? personal : alias != null ? alias : address;
    }

    void editPersonalName(Session session) { editPersonalName(session, session.selected); }

    void editPersonalName(Session session, String address) {
        if (address == null || addressBook == null || !session.known.contains(address)) return;
        input(session, "personal_name_title", "personal_name_prompt",
                safePrefill(session.player, session.personalNames.get(address)), answer -> {
            String name = answer.trim();
            addressBook.setPersonalName(session.player, address, name.substring(0, Math.min(40, name.length())));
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
        input(session, "search_title", StargatePlayerPluginSettings.streamerMode(session.player)
                ? "tc.stargate.streamer.search_prompt" : "search_prompt", safePrefill(session.player, session.search), answer -> {
            session.search = answer.trim();
            session.page = 0;
            if (session.selected != null && !visibleAddresses(session).contains(session.selected)) session.selected = null;
            session.overlay.update();
        });
    }

    boolean canDial(Session session) {
        String address = session.selected;
        if (address == null || session.loading || session.restrictedAddresses.contains(address)) return false;
        if (session.localAddresses.contains(address)) return true;
        if (address.equals(session.manualTarget) && !session.addresses.contains(address)) {
            try {
                if (gates.gateByAddress(address) != null) return true;
            } catch (SQLException ex) { databaseError(session.player, ex); return false; }
            return network.isReady() && de.omegazirkel.risingworld.tools.ExternalDataConsent.isGranted(
                    session.player, de.omegazirkel.risingworld.tools.ExternalDataConsent.Purpose.STARGATE);
        }
        if (!network.isReady()) return false;
        var data = network.metadata(session.player, address, session.sharedOnly);
        if (data == null) return false;
        String server = data.serverId();
        return server == null || network.worlds(session.player).stream()
                .anyMatch(world -> server.equals(world.serverId()) && world.online());
    }

    void dial(Session session) {
        if (!valid(session) || !canDial(session)) return;
        String target = session.selected;
        boolean manual = target.equals(session.manualTarget);
        if (!manual && !visibleAddresses(session).contains(target)) return;
        boolean known = addressBook != null && addressBook.knownAddresses(session.player).contains(target);
        boolean shared = addressBook != null && addressBook.sharedFromFaction(session.player).contains(target);
        boolean allLocal = StargatePlayerPluginSettings.showAllLocal(session.player);
        GateVisibility visibility = GateVisibility.resolve(known, shared,
                session.localAddresses.contains(target), session.player.isAdmin(), allLocal);
        if (visibility == GateVisibility.UNKNOWN) {
            if (!manual || session.adminOnly.contains(target)) return;
            // Manual addresses have always been dialable without a book entry.
            visibility = GateVisibility.KNOWN;
        }
        var view = network.gateView(session.gateId);
        if (!view.ready() || !view.state().equals("IDLE")) return;
        dialAddress(session.player, session.gateId, target, visibility.discoverOnOpen());
        session.overlay.update();
    }

    void discover(Session session) {
        if (discovery == null || !valid(session) || session.loading
                || session.overlay instanceof SectorOverlay overlay && !overlay.localWorld()) return;
        if (!network.gateView(session.gateId).ready()
                || !network.gateView(session.gateId).state().equals("IDLE")) return;
        discovery.attempt(session.player, session.gateId);
    }

    boolean hasDiscoveryTargets(Session session) {
        try {
            if (discovery == null) return false;
            long next = discovery.cooldownUntil(session.player);
            long remaining = next - System.currentTimeMillis();
            if (remaining > 0) {
                if (session.cooldown != next) {
                    session.cooldown = next;
                    // Do not retain the map or the player for a potentially long cooldown.
                    String uid = session.uid;
                    plugin.executeDelayed(remaining / 1000f + .1f, () -> cooldownEnded(uid, next));
                }
                return false;
            }
            return discovery.hasAvailable(session.player, session.gateId);
        }
        catch (SQLException ex) {
            OZStargate.logger().warn("Cannot read Stargate discovery availability: " + ex.getMessage());
            return false;
        }
    }

    private void cooldownEnded(String uid, long deadline) {
        Session current = sessions.get(uid);
        if (current != null && current.cooldown == deadline && valid(current)) {
            current.cooldown = 0;
            current.overlay.updateDiscovery();
        }
    }

    public void discoveryAvailabilityChanged() {
        for (Session session : new ArrayList<>(sessions.values()))
            if (valid(session)) session.overlay.updateDiscovery();
    }

    void manual(Session session) {
        if (StargatePlayerPluginSettings.streamerMode(session.player)) return;
        input(session, "manual_title", "manual_prompt", "", answer -> {
            if (answer.isBlank() || StargatePlayerPluginSettings.streamerMode(session.player)) return;
            String target = answer.trim().toUpperCase(Locale.ROOT);
            if (!target.matches("[A-Z0-9]{16}") || target.equals(session.own)
                    || target.equals(network.globalAddress(session.gateId))) {
                session.player.sendTextMessage(text(session, "manual_invalid"));
                return;
            }
            session.selected = session.manualTarget = target;
            session.overlay.update();
        });
    }

    void copy(Session session, String address) {
        if (address == null || !valid(session)) return;
        Runnable show = () -> {
            if (address.equals(session.own) || address.equals(session.selected))
                input(session, "copy", "copy_prompt", address, ignored -> { });
        };
        if (StargatePlayerPluginSettings.streamerMode(session.player))
            confirm(session, "copy", "copy_warning", show);
        else show.run();
    }

    void editAlias(Session session) {
        if (!session.player.isAdmin()) return;
        input(session, "alias_title", "alias_prompt", safePrefill(session.player, network.gateAlias(session.gateId)),
                answer -> {
                    if (!session.player.isAdmin()) return;
                    network.setGateAlias(session.player, session.gateId, answer.isBlank() ? "-" : answer);
                    addressesChanged();
                });
    }

    boolean isEntryAddress(String address) {
        return addressBook != null && addressBook.isEntryAddress(address);
    }

    void selectEntryGate(Session session) {
        if (!session.player.isAdmin() || session.entryGate) return;
        confirm(session, "entry_gate_title", "entry_gate_confirm", () -> {
            if (!session.player.isAdmin()) return;
            try {
                gates.setEntryGate(session.gateId);
                network.syncEntryGate();
                addressesChanged();
            } catch (SQLException ex) { databaseError(session.player, ex); }
        });
    }

    void toggleStartGate(Session session) {
        if (!session.player.isAdmin()) return;
        boolean next = !session.startGate;
        confirm(session, "start_gate_title", next ? "start_gate_enable" : "start_gate_disable", () -> {
            if (!session.player.isAdmin()) return;
            try {
                gates.setStartGate(session.gateId, next);
                addressesChanged();
            } catch (SQLException ex) { databaseError(session.player, ex); }
        });
    }

    private String text(Session session, String key) {
        return i18n.get(key.startsWith("tc.") ? key : "tc.stargate.dhd." + key, session.player);
    }

    private void confirm(Session session, String title, String prompt, Runnable action) {
        if (!valid(session)) return;
        Object token = new Object();
        inputDialogs.put(session.uid, token);
        session.player.showMessageBox(MessageBoxButtons.Yes_No, text(session, title), text(session, prompt), 0,
                answer -> plugin.enqueue(() -> {
                    if (inputDialogs.remove(session.uid, token) && answer == 0 && valid(session)) action.run();
                }));
    }

    private void input(Session session, String title, String prompt, String value, Consumer<String> action) {
        if (!valid(session)) return;
        showInputDialog(session.player, text(session, title), text(session, prompt), value, answer -> {
            if (answer != null && valid(session)) action.accept(answer);
        });
    }

    private void dialAddress(Player player, String source, String target, boolean discoverOnOpen) {
        try {
            String localTarget = gates.gateByAddress(target);
            if (!discoverOnOpen && (localTarget == null || !target.equals(gates.localAddress(localTarget)))) return;
            if (localTarget != null && localDial.isLocal(localTarget)) localDial.dial(player, source, localTarget, discoverOnOpen);
            else network.dial(player, target, source, discoverOnOpen);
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
        Session session = sessions.get(player.getUID());
        if (inputDialogs.remove(player.getUID()) != null && player.isConnected()) {
            player.closeAllActiveUIWindows();
            if (session != null) {
                player.removeUIElement(session.overlay);
                player.addUIElement(session.overlay, UITarget.Modal);
            }
        }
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
        for (Session session : new ArrayList<>(sessions.values())) if (valid(session)) {
            session.overlay.statusChanged();
            countdown(session);
        }
    }

    void countdown(Session session) {
        long deadline = network.closingAtNanos(session.gateId);
        if (session.ticking || !(session.overlay instanceof SectorOverlay overlay)
                || deadline == 0 || deadline <= System.nanoTime()) return;
        session.ticking = true;
        plugin.executeDelayed(.5f, () -> {
            session.ticking = false;
            if (!valid(session)) return;
            overlay.countdown();
            countdown(session);
        });
    }

    public void zoom(net.risingworld.api.events.player.ui.PlayerUIZoomViewChangeEvent event) {
        Session session = sessions.get(event.getPlayer().getUID());
        if (session != null && session.overlay instanceof SectorOverlay overlay) overlay.zoom(event);
    }

    void close(Session session) {
        if (!sessions.remove(session.uid, session)) return;
        inputDialogs.remove(session.uid);
        if (session.player.isConnected()) session.overlay.dismiss();
    }

    public void disconnect(Player player) {
        String uid = player.getUID();
        sessions.remove(uid); selections.remove(uid); reopening.remove(uid); inputDialogs.remove(uid);
        if (discovery != null) discovery.disconnect(player.getUID());
    }

    public void close() {
        for (Session session : new ArrayList<>(sessions.values())) close(session);
        selections.clear(); reopening.clear(); inputDialogs.clear();
        network.setStateObserver(() -> { });
        network.setMetadataObserver(() -> { });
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
