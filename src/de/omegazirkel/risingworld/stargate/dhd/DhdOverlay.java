package de.omegazirkel.risingworld.stargate.dhd;

import de.omegazirkel.risingworld.stargate.network.GateNetworkClient;
import de.omegazirkel.risingworld.stargate.ui.StargatePlayerPluginSettings;
import de.omegazirkel.risingworld.stargate.ui.GatePresentation;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.ui.AdvancedButton;
import de.omegazirkel.risingworld.tools.ui.AdvancedButtonFactory;
import de.omegazirkel.risingworld.tools.ui.AdvancedBaseButton;
import de.omegazirkel.risingworld.tools.ui.AdvancedButtonState;

import net.risingworld.api.ui.UILabel;
import net.risingworld.api.ui.UIElement;
import net.risingworld.api.ui.style.Pivot;
import net.risingworld.api.ui.style.Position;
import net.risingworld.api.ui.style.TextAnchor;
import net.risingworld.api.ui.style.Unit;

/** Uses the standard Tools modal, buttons and lifecycle. */
final class DhdOverlay extends DhdPanel {
    private static final int LOCAL_BORDER = 0x286B43FF;
    private static final int REMOTE_BORDER = 0xD47A22FF;
    private static final int SHARED_BORDER = 0x3979E0FF;
    private static final int RESTRICTED_BORDER = 0xD54E4EFF;
    private final DhdService.Session session;
    private final DhdService service;
    private final GateNetworkClient network;
    private final I18n i18n;
    private final UILabel title;
    private final UILabel status;
    private final UILabel selection;
    private final UILabel pageLabel;
    private final UILabel[] chevrons = new UILabel[7];
    static final int PAGE_SIZE = 20;
    private final AdvancedButton[] rows = new AdvancedButton[PAGE_SIZE];
    private final UIElement[] rowFrames = new UIElement[PAGE_SIZE];
    private final UIElement[] underlines = new UIElement[PAGE_SIZE];
    private final AdvancedButton previous;
    private final AdvancedButton next;
    private final AdvancedButton refresh;
    private final AdvancedButton networkFilter;
    private final AdvancedButton search;
    private final AdvancedButton manual;
    private final AdvancedButton dial;
    private final AdvancedButton discover;
    private final AdvancedButton editAlias;
    private final AdvancedButton startGate;
    private final AdvancedButton entryGate;
    private final AdvancedButton share;
    private final AdvancedButton shareAll;
    private final AdvancedButton personalName;

    DhdOverlay(DhdService.Session session, DhdService service, GateNetworkClient network, I18n i18n) {
        super(session.player);
        this.session = session; this.service = service; this.network = network; this.i18n = i18n;
        rebuild();
        // BasePluginOverlay adds the header title before its other controls.
        title = (UILabel) panel.getChilds().getFirst();
        status = label(16, 12, 18);
        status.style.width.set(53, Unit.Percent);
        selection = label(16, 42, 14);
        selection.style.width.set(50, Unit.Percent);
        entryGate = button("★", 54, 12, 4, () -> service.selectEntryGate(session), true);
        entryGate.setTextTooltip(text("tooltip_entry_gate"));
        entryGate.style.height.set(26, Unit.Pixel);
        entryGate.setVisible(session.player.isAdmin());
        startGate = AdvancedButtonFactory.custom(
                new AdvancedButtonState(AdvancedBaseButton.State.DEFAULT, REMOTE_BORDER, 0x684022FF,
                        0xF4F0E6FF, REMOTE_BORDER, 0x824F29FF, "O", event -> service.toggleStartGate(session)),
                new AdvancedButtonState(AdvancedBaseButton.State.EXTRA_1, LOCAL_BORDER, 0x286B43FF,
                        null, LOCAL_BORDER, 0x357D52FF, "I", null),
                new AdvancedButtonState(AdvancedBaseButton.State.DISABLED, 0x555555FF, 0x303030DD,
                        0x999999FF, 0x555555FF, 0x303030DD, null, null));
        startGate.setPivot(Pivot.UpperLeft);
        startGate.style.position.set(Position.Absolute);
        startGate.style.left.set(59, Unit.Percent);
        startGate.style.top.set(12, Unit.Pixel);
        startGate.style.width.set(4, Unit.Percent);
        body.addChild(startGate);
        startGate.style.height.set(26, Unit.Pixel);
        startGate.setVisible(session.player.isAdmin());
        editAlias = button("✎", 85, 12, 4, () -> service.editAlias(session), true);
        editAlias.setTextTooltip(text("alias_title"));
        editAlias.style.height.set(26, Unit.Pixel);
        editAlias.setVisible(session.player.isAdmin());
        personalName = button("▤", 90, 12, 4, () -> service.editPersonalName(session), true);
        personalName.setTextTooltip(text("tooltip_personal_name"));
        personalName.style.height.set(26, Unit.Pixel);
        refresh = button("↻", 95, 12, 4, () -> service.refreshFromRelay(session), true);
        refresh.setTextTooltip(text("refresh"));
        refresh.style.height.set(26, Unit.Pixel);
        networkFilter = toggleButton("network_filter", 55, 48, 20, () -> service.toggleNetwork(session));
        networkFilter.style.height.set(34, Unit.Pixel);
        search = toggleButton("search", 77, 48, 20, () -> service.search(session));
        search.style.height.set(34, Unit.Pixel);
        for (int i = 0; i < chevrons.length; i++) {
            UILabel chevron = new UILabel(Integer.toString(i + 1));
            chevron.setPivot(Pivot.UpperLeft);
            chevron.style.position.set(Position.Absolute);
            chevron.style.left.set(64 + i * 3, Unit.Percent);
            chevron.style.top.set(12, Unit.Pixel);
            chevron.style.width.set(2.5f, Unit.Percent);
            chevron.style.height.set(26, Unit.Pixel);
            chevron.setTextAlign(TextAnchor.MiddleCenter);
            chevron.setFontSize(16);
            body.addChild(chevron); chevrons[i] = chevron;
        }
        for (int i = 0; i < rows.length; i++) {
            final int slot = i;
            UIElement frame = new UIElement();
            frame.setPivot(Pivot.UpperLeft);
            frame.style.position.set(Position.Absolute);
            frame.style.left.set(2 + (i % 4) * 24, Unit.Percent);
            frame.style.top.set(96 + (i / 4) * 42, Unit.Pixel);
            frame.style.width.set(22, Unit.Percent);
            frame.style.height.set(36, Unit.Pixel);
            frame.setBackgroundColor(0x201B13D8);
            frame.setBorder(2);
            frame.setClickable(false);
            frame.setPickable(false);
            body.addChild(frame); rowFrames[i] = frame;
            AdvancedButton row = AdvancedButtonFactory.custom(
                    new AdvancedButtonState(AdvancedBaseButton.State.DEFAULT, 0x00000000, 0x00000000,
                            0xF4F0E6FF, 0x00000000, 0xD7AE5533, "", event -> service.select(session, slot)));
            row.setPivot(Pivot.UpperLeft);
            row.style.position.set(Position.Absolute);
            row.style.left.set(2 + (i % 4) * 24, Unit.Percent);
            row.style.top.set(96 + (i / 4) * 42, Unit.Pixel);
            row.style.width.set(22, Unit.Percent);
            row.style.height.set(36, Unit.Pixel);
            row.setBorder(0);
            row.setHoverBorderWidth(0);
            UIElement underline = new UIElement();
            underline.setPivot(Pivot.UpperLeft);
            underline.style.position.set(Position.Absolute);
            underline.style.left.set(16, Unit.Percent);
            underline.style.top.set(31, Unit.Pixel);
            underline.style.width.set(68, Unit.Percent);
            underline.style.height.set(1, Unit.Pixel);
            underline.setBackgroundColor(0xE7D39CFF);
            row.addChild(underline); underlines[i] = underline;
            body.addChild(row); rows[i] = row;
        }
        pageLabel = label(0, 330, 14);
        pageLabel.style.width.set(100, Unit.Percent);
        pageLabel.setTextAlign(TextAnchor.MiddleCenter);
        previous = button("previous", 2, 330, 20, () -> service.page(session, -1));
        next = button("next", 78, 330, 20, () -> service.page(session, 1));
        shareAll = toggleButton("share_all", 2, 380, 18, () -> service.toggleAll(session));
        share = toggleButton("share", 20, 380, 18, () -> service.toggleShare(session));
        manual = button("manual", 38, 380, 18, () -> service.manual(session));
        dial = button("dial", 56, 380, 18, () -> service.dial(session));
        discover = button("discover", 74, 380, 24, () -> service.discover(session));
        update();
    }

    @Override protected I18n t() { return i18n; }
    private String text(String key) { return i18n.get("tc.stargate.dhd." + key, uiPlayer); }
    @Override protected String titleText() {
        if (session.personalNames.containsKey(session.own))
            return text("title").replace("PH_GATE", service.label(session, session.own));
        String alias = network.gateAlias(session.gateId);
        if (StargatePlayerPluginSettings.streamerMode(session.player))
            return text("title").replace("PH_GATE", GatePresentation.label(i18n, session.player, null, alias));
        String gate = network.localAddress(session.gateId);
        String global = network.globalAddress(session.gateId);
        if (global != null) gate += " / " + global;
        if (alias != null) gate = alias.substring(0, Math.min(20, alias.length())) + " · " + gate;
        return text("title").replace("PH_GATE", gate);
    }
    @Override protected String descriptionText() { return text("description"); }
    @Override protected String legendText() { return text("legend"); }
    @Override protected float panelWidthPercent() { return 64f; }

    private UILabel label(int x, int y, int size) {
        UILabel label = new UILabel(""); label.setPivot(Pivot.UpperLeft); label.setPosition(x, y, false);
        label.setFontSize(size); body.addChild(label); return label;
    }

    private AdvancedButton button(String key, int left, int top, int width, Runnable action) {
        return button(key, left, top, width, action, false);
    }

    private AdvancedButton button(String key, int left, int top, int width, Runnable action, boolean literal) {
        AdvancedButton button = AdvancedButtonFactory.custom(
                new AdvancedButtonState(AdvancedBaseButton.State.DEFAULT, 0x8A6A2DFF, 0x201B13D8,
                        0xF4F0E6FF, 0xD7AE55FF, 0x342915E8, literal ? key : text(key), event -> action.run()),
                new AdvancedButtonState(AdvancedBaseButton.State.DISABLED, 0x555555FF, 0x303030DD,
                        0x999999FF, 0x555555FF, 0x303030DD, null, null));
        button.setPivot(Pivot.UpperLeft); button.style.position.set(Position.Absolute); button.style.left.set(left, Unit.Percent); button.style.top.set(top, Unit.Pixel);
        button.style.width.set(width, Unit.Percent); button.style.height.set(38, Unit.Pixel); body.addChild(button); return button;
    }

    private AdvancedButton toggleButton(String key, int left, int top, int width, Runnable action) {
        AdvancedButton button = AdvancedButtonFactory.custom(
                new AdvancedButtonState(AdvancedBaseButton.State.DEFAULT, 0x8A6A2DFF, 0x201B13D8,
                        0xF4F0E6FF, 0xD7AE55FF, 0x342915E8, text(key), event -> action.run()),
                new AdvancedButtonState(AdvancedBaseButton.State.EXTRA_1, LOCAL_BORDER, 0x286B43FF,
                        null, LOCAL_BORDER, 0x357D52FF, null, null),
                new AdvancedButtonState(AdvancedBaseButton.State.DISABLED, 0x555555FF, 0x303030DD,
                        0x999999FF, 0x555555FF, 0x303030DD, null, null));
        button.setPivot(Pivot.UpperLeft); button.style.position.set(Position.Absolute); button.style.left.set(left, Unit.Percent); button.style.top.set(top, Unit.Pixel);
        button.style.width.set(width, Unit.Percent); button.style.height.set(38, Unit.Pixel); body.addChild(button); return button;
    }

    void update() {
        java.util.List<String> visible = DhdService.visibleAddresses(session);
        GateNetworkClient.GateView view = network.gateView(session.gateId);
        String state = !view.ready() ? "offline" : view.state().equals("OPEN")
                ? (view.direction().equals("INCOMING") ? "open_incoming" : "open_outgoing") : view.state().toLowerCase(java.util.Locale.ROOT);
        title.setText(titleText());
        boolean streamer = StargatePlayerPluginSettings.streamerMode(session.player);
        status.setText(text("state_" + state) + (view.peerGateId().isEmpty() ? ""
                : " · " + network.gateLabel(session.player, view.peerGateId())));
        selection.setText(session.loading ? text("loading") : session.failed && session.selected == null ? text("load_failed")
                : visible.isEmpty() && session.selected == null ? text("empty") : session.selected == null ? text("choose")
                : text("selected").replace("PH_GATE", service.label(session, session.selected)));
        for (int i = 0; i < chevrons.length; i++) {
            boolean lit = view.ready() && (view.state().equals("OPEN") || i < view.chevrons());
            chevrons[i].setBackgroundColor(lit ? 0xBD8E36FF : 0x252525FF);
        }
        for (int i = 0; i < rows.length; i++) {
            int index = session.page * PAGE_SIZE + i;
            boolean present = index < visible.size();
            rowFrames[i].setVisible(present);
            rows[i].setVisible(present);
            rows[i].setClickable(present && !session.loading);
            underlines[i].setVisible(present && session.sharedOwn.contains(visible.get(index)));
            if (present) {
                String address = visible.get(index);
                String alias = session.aliases.get(address);
                rowFrames[i].setBorderColor(session.restrictedAddresses.contains(address) ? RESTRICTED_BORDER
                        : session.sharedOnly.contains(address) ? SHARED_BORDER
                        : session.localAddresses.contains(address) ? LOCAL_BORDER : REMOTE_BORDER);
                String label = streamer ? streamerLabel(address) : truncate(normalLabel(address, alias), 24);
                if (service.isEntryAddress(address)) label = "★ " + label;
                rows[i].setText(address.equals(session.selected) ? "▸ " + label : label);
            }
        }
        int pages = Math.max(1, (visible.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        pageLabel.setText(text("page").replace("PH_PAGE", Integer.toString(session.page + 1)).replace("PH_TOTAL", Integer.toString(pages)));
        available(previous, !session.loading && session.page > 0);
        available(next, !session.loading && session.page + 1 < pages);
        available(refresh, !session.loading && view.ready());
        boolean networkAvailable = network.isReady() &&
                de.omegazirkel.risingworld.tools.ExternalDataConsent.isGranted(session.player,
                        de.omegazirkel.risingworld.tools.ExternalDataConsent.Purpose.STARGATE);
        networkFilter.setState(networkAvailable
                ? session.showNetwork ? AdvancedBaseButton.State.EXTRA_1 : AdvancedBaseButton.State.DEFAULT
                : AdvancedBaseButton.State.DISABLED);
        search.setState(session.search.isBlank() ? AdvancedBaseButton.State.DEFAULT : AdvancedBaseButton.State.EXTRA_1);
        manual.setTextTooltip(streamer ? i18n.get("tc.stargate.streamer.address_hidden", uiPlayer) : "");
        available(manual, !streamer && !session.loading && view.ready() && view.state().equals("IDLE"));
        available(dial, !session.loading && view.ready() && view.state().equals("IDLE") && session.selected != null
                && service.canDial(session));
        updateDiscovery(view);
        share.setVisible(service.hasFaction(session));
        share.setState(!session.loading && service.canShare(session)
                ? session.selected != null && session.sharedOwn.contains(session.selected)
                    ? AdvancedBaseButton.State.EXTRA_1 : AdvancedBaseButton.State.DEFAULT
                : AdvancedBaseButton.State.DISABLED);
        shareAll.setVisible(service.hasFaction(session));
        shareAll.setState(!session.loading && service.hasFaction(session)
                ? service.allShared(session) ? AdvancedBaseButton.State.EXTRA_1 : AdvancedBaseButton.State.DEFAULT
                : AdvancedBaseButton.State.DISABLED);
        available(personalName, !session.loading && session.selected != null && !session.sharedOnly.contains(session.selected));
        available(editAlias, session.player.isAdmin() && !session.loading);
        available(entryGate, session.player.isAdmin() && !session.loading && !session.entryGate);
        startGate.setState(!session.player.isAdmin() || session.loading ? AdvancedBaseButton.State.DISABLED
                : session.startGate ? AdvancedBaseButton.State.EXTRA_1 : AdvancedBaseButton.State.DEFAULT);
        startGate.setTextTooltip(text(session.startGate ? "tooltip_start_gate_disable" : "tooltip_start_gate_enable"));
    }

    private String normalLabel(String address, String alias) {
        String mode = StargatePlayerPluginSettings.addressMode(session.player);
        String personal = session.personalNames.get(address);
        boolean own = mode.equals(StargatePlayerPluginSettings.ADDRESS_OWN);
        if (own && personal != null) return personal;
        if ((own || mode.equals(StargatePlayerPluginSettings.ADDRESS_ALIASES)) && alias != null) return alias;
        return network.displayAddress(address, own ? StargatePlayerPluginSettings.ADDRESS_NETWORK : mode);
    }

    private String streamerLabel(String address) {
        String number = (session.addresses.indexOf(address) + 1) + " · ";
        return number + truncate(GatePresentation.label(i18n, session.player,
                session.personalNames.get(address), session.aliases.get(address)), 24 - number.length());
    }

    private static String truncate(String value, int limit) {
        return value.substring(0, Math.min(limit, value.length()));
    }

    void updateDiscovery() { updateDiscovery(network.gateView(session.gateId)); }

    private void updateDiscovery(GateNetworkClient.GateView view) {
        boolean hasTargets = service.hasDiscoveryTargets(session);
        available(discover, hasTargets && !session.loading && view.ready() && view.state().equals("IDLE"));
        discover.setText(text(hasTargets ? "discover" : "discover_unavailable"));
    }

    private static void available(AdvancedButton button, boolean enabled) {
        button.setState(enabled ? AdvancedBaseButton.State.DEFAULT : AdvancedBaseButton.State.DISABLED);
    }

    @Override protected void close() { service.close(session); }
    void dismiss() { super.close(); }
}
