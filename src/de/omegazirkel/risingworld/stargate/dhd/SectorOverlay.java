package de.omegazirkel.risingworld.stargate.dhd;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import de.omegazirkel.risingworld.stargate.PluginSettings;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient.GateMetadata;
import de.omegazirkel.risingworld.stargate.network.GateNetworkClient.WorldInfo;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;
import de.omegazirkel.risingworld.stargate.ui.GatePresentation;
import de.omegazirkel.risingworld.stargate.ui.StargatePlayerPluginSettings;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.ui.AssetManager;
import de.omegazirkel.risingworld.tools.ui.OZUIElement;
import de.omegazirkel.risingworld.tools.ui.theme.UITheme;
import net.risingworld.api.Server;
import net.risingworld.api.events.player.ui.PlayerUIZoomViewChangeEvent;
import net.risingworld.api.ui.UIElement;
import net.risingworld.api.ui.UILabel;
import net.risingworld.api.ui.style.*;

final class SectorOverlay extends DhdPanel {
    private static final String UNKNOWN = "\u0001";
    private static final int GOLD = 0xD6B268FF, ACTIVE = 0x317650FF, DARK = 0x252A2EFF;
    private static final int ROWS = 10;
    private final DhdService.Session session;
    private final DhdService service;
    private final GateNetworkClient network;
    private final I18n i18n;
    private final SectorMap map;
    private final UILabel source, target, time;
    private final UILabel[] locks = new UILabel[7];
    private final OZUIElement edit, rename, alias, entry, spawn, manual, share, copy, dial, discover, bulk;
    private final UIElement legend = new UIElement();
    private final UIElement sidebar = new UIElement(), area = new UIElement(), missing = new UIElement();
    private final Map<String, GateMetadata> metadata = new LinkedHashMap<>();
    private final Map<String, WorldInfo> worlds = new LinkedHashMap<>();
    private List<String> displayed = List.of(), unmapped = List.of();
    private long revision = -1;
    private String world = "";
    private int worldPage, listPage;
    private boolean legendVisible, revoke, expanded, streamer, available, wasIdle;
    private long seconds = -1;

    SectorOverlay(DhdService.Session session, DhdService service, GateNetworkClient network, I18n i18n) {
        super(session.player);
        this.session = session;
        this.service = service;
        this.network = network;
        this.i18n = i18n;
        expanded = StargatePlayerPluginSettings.worldList(uiPlayer);
        panel = new OZUIElement();
        panel.setPivot(Pivot.MiddleCenter);
        panel.setPosition(50, 50, true);
        panel.setSize(panelWidthPercent(), 80, true);
        UITheme.applyBackground(panel, "panel.background", 0x000000DB);
        panel.setBorderColor(UITheme.color("panel.border", 0xF2BF4099));
        panel.setBorder(1);
        addChild(panel);

        body = new OZUIElement();
        body.setAbsolute();
        body.setPivot(Pivot.UpperLeft);
        body.setPosition(0, 80, false);
        body.style.bottom.set(0, Unit.Pixel);
        body.style.width.set(100, Unit.Percent);
        body.style.flexDirection.set(FlexDirection.Row);
        body.style.overflow.set(Overflow.Hidden);
        panel.addChild(body);

        source = caption(panel, "", 1, 6, 32, 34, 18);
        target = caption(panel, "", 34, 6, 44, 34, 17);
        rename = icon(panel, "rename", "tooltip_personal_name", 10, 41, () -> service.editPersonalName(session, session.own));
        alias = icon(panel, "alias", "alias_title", 48, 41, () -> service.editAlias(session));
        entry = icon(panel, "entry", "tooltip_entry_gate", 86, 41, () -> service.selectEntryGate(session));
        spawn = icon(panel, "spawn", "start_gate_title", 124, 41, () -> service.toggleStartGate(session));
        icon(panel, "copy", "copy", 162, 41, () -> service.copy(session, session.own));
        edit = box(panel, 34, 6, 44, 34, () -> service.editPersonalName(session));
        edit.setTextTooltip(text("tooltip_personal_name"));
        UIElement line = new UIElement();
        place(panel, line, 36, 59, 31, 2);
        line.setBackgroundColor(GOLD);
        for (int i = 0; i < locks.length; i++) locks[i] = caption(panel, String.valueOf(i + 1), 34 + i * 5, 44, 3.6f, 31, 16);
        time = caption(panel, "", 69, 44, 8, 31, 16);
        time.setBackgroundColor(DARK);
        manual = icon(panel, "address", "manual", -86, 5, () -> service.manual(session));
        share = icon(panel, "share", "share", -48, 5, () -> service.toggleShare(session));
        copy = icon(panel, "copy", "copy", -10, 5, () -> service.copy(session, session.selected));
        dial = icon(panel, "dial", "dial", -48, 41, () -> service.dial(session));
        discover = icon(panel, "discover", "discover", -10, 41, () -> service.discover(session));
        sidebar.style.position.set(Position.Relative);
        sidebar.style.width.set(19, Unit.Percent);
        sidebar.style.flexShrink.set(0);
        area.style.position.set(Position.Relative);
        area.style.flexGrow.set(1);
        area.style.flexBasis.set(0, Unit.Pixel);
        for (UIElement child : List.of(sidebar, area)) {
            child.setPivot(Pivot.UpperLeft);
            child.style.height.set(100, Unit.Percent);
            body.addChild(child);
        }
        map = new SectorMap(this, address -> service.select(session, address));
        map.view.setPivot(Pivot.UpperLeft);
        map.view.setPosition(0, 0, false);
        map.view.setSize(100, 100, true);
        area.addChild(map.view);
        bulk = icon(area, "share-world", "share_world", 10, 10, this::shareWorld);
        icon(area, "network", "worlds", 10, 50, this::toggleList);
        icon(area, "legend", "map_legend", 10, 90, this::toggleLegend);
        place(area, missing, 5, 0, 94, 40);
        missing.style.top.reset();
        missing.style.bottom.set(0, Unit.Pixel);
        layout();
        buildLegend();
    }

    private void buildLegend() {
        legend.setPivot(Pivot.UpperLeft);
        legend.setPosition(52, 90, false);
        legend.setSize(225, 338, false);
        legend.setBackgroundColor(0x12191DF5);
        int y = 5;
        for (String key : List.of("default", "ocean", "dry", "snow", "unknown", "current", "destination")) {
            UILabel label = caption(legend, text(key), 3, y, 94, 27, 13);
            if (key.equals("current") || key.equals("destination")) {
                label.setBorder(2);
                label.setBorderColor(key.equals("current") ? 0x52E7FFFF : GOLD);
            } else label.setBackgroundColor(color(key));
            y += 30;
        }
        for (String id : List.of("star", "wilderness", "faction", "admin-eye")) {
            image(legend, id, 6, y, 26);
            caption(legend, text(id.equals("star") ? "is_entry" : id), 16, y, 82, 27, 13);
            y += 30;
        }
        legend.setVisible(false);
        area.addChild(legend);
    }

    private void toggleLegend() {
        legendVisible = !legendVisible;
        legend.setVisible(legendVisible);
    }

    @Override protected I18n t() { return i18n; }
    @Override protected void close() { service.close(session); }
    String text(String key) { return i18n.get("tc.stargate.dhd." + key, uiPlayer); }
    float initialWidth() { return Math.max(1000, uiPlayer.getScreenResolutionX()); }
    float initialHeight() { return Math.max(500, uiPlayer.getScreenResolutionY() * .8f - 80); }
    void zoom(PlayerUIZoomViewChangeEvent event) { map.change(event); }

    private static void place(UIElement parent, UIElement child, float x, int y, float width, int height) {
        child.setPivot(Pivot.UpperLeft);
        child.style.position.set(Position.Absolute);
        child.style.left.set(x, Unit.Percent);
        child.style.top.set(y, Unit.Pixel);
        child.style.width.set(width, Unit.Percent);
        child.style.height.set(height, Unit.Pixel);
        parent.addChild(child);
    }

    static UILabel caption(UIElement parent, String value, float x, int y, float width, int height, int size) {
        UILabel label = new UILabel(value);
        label.setFontSize(size);
        label.setPickable(false);
        label.style.overflow.set(Overflow.Hidden);
        place(parent, label, x, y, width, height);
        // UILabel.setPivot also changes text alignment.
        label.setTextAlign(TextAnchor.MiddleCenter);
        return label;
    }

    private static OZUIElement box(UIElement parent, float x, int y, float width, int height, Runnable action) {
        OZUIElement button = new OZUIElement();
        place(parent, button, x, y, width, height);
        button.setClickable(true);
        button.setClickAction(event -> action.run());
        button.setBorderEdgeRadius(4, false);
        button.setHoverBackgroundColor(0xB78F3844);
        button.setHoverBorderColor(GOLD);
        return button;
    }

    private OZUIElement icon(UIElement parent, String id, String tooltip, float x, int y, Runnable action) {
        OZUIElement button = box(parent, 0, y, 4, 34, action);
        if (x < 0) {
            button.style.left.reset();
            button.style.right.set(-x, Unit.Pixel);
        } else button.style.left.set(x, Unit.Pixel);
        button.style.width.set(34, Unit.Pixel);
        button.setTextTooltip(text(tooltip));
        button.setBackgroundColor(DARK);
        button.setBorder(1);
        button.setBorderColor(0x997D46FF);
        image(button, id, 3, 3, 26);
        return button;
    }

    private void image(UIElement parent, String id, int x, int y, int size) {
        if (id.equals("wilderness")) {
            UILabel star = new UILabel("★");
            star.setPickable(false);
            star.setPivot(Pivot.UpperLeft);
            star.setPosition(x, y, false);
            star.setSize(size, size, false);
            star.setTextAlign(TextAnchor.MiddleCenter);
            star.setFontSize(24);
            star.setFontColor(0x49F57AFF);
            parent.addChild(star);
            return;
        }
        UIElement image = new UIElement();
        image.setPickable(false);
        image.setPivot(Pivot.UpperLeft);
        image.setPosition(x, y, false);
        image.setSize(size, size, false);
        image.style.backgroundImage.set(AssetManager.getIcon(uiPlayer, "stargate-dhd-" + id));
        image.style.backgroundImageScaleMode.set(ScaleMode.ScaleToFit);
        parent.addChild(image);
    }

    private String marker(String address) {
        if (address.equals(session.spawnAddress)) return "wilderness";
        if (session.sharedOnly.contains(address)) return "faction";
        return session.adminOnly.contains(address) ? "admin-eye" : null;
    }

    void mark(UIElement tile, String address, int x, int y) {
        String id = marker(address);
        if (id != null) image(tile, id, x, y, 26);
    }

    void star(UIElement tile) { image(tile, "star", 49, -12, 26); }

    private void toggleList() {
        expanded = !expanded;
        StargatePlayerPluginSettings.setWorldList(uiPlayer, expanded);
        layout();
    }

    private void layout() {
        sidebar.style.display.set(expanded ? DisplayStyle.Flex : DisplayStyle.None);
        sidebar.updateStyle();
    }

    @Override void update() {
        boolean hidden = StargatePlayerPluginSettings.streamerMode(uiPlayer);
        if ((!session.loading && revision != session.revision) || (revision >= 0 && hidden != streamer)) {
            boolean first = revision < 0;
            streamer = hidden;
            revision = session.revision;
            worlds.clear();
            worlds.put("", new WorldInfo("", text("local"), true));
            for (WorldInfo info : network.worlds(uiPlayer)) worlds.put(info.serverId(), info);
            metadata.clear();
            collect(session.own);
            for (String address : session.addresses) collect(address);
            if (!worlds.containsKey(world)) { world = ""; first = true; }
            showWorld(first);
            if (wasIdle) refreshDiscovery();
        }
        source.setText(text("title").replace("PH_GATE", service.label(session, session.own)));
        target.setText(session.loading ? text("loading") : session.failed ? text("load_failed")
                : session.selected == null ? text("choose") : text("selected").replace("PH_GATE", service.label(session, session.selected)));
        map.select(session.selected);
        if (!unmapped.isEmpty()) drawList();
        boolean admin = uiPlayer.isAdmin() && !session.loading;
        enable(edit, session.selected != null && session.known.contains(session.selected));
        enable(rename, session.known.contains(session.own));
        enable(alias, admin);
        enable(entry, admin && !session.entryGate);
        entry.setBackgroundColor(session.entryGate ? ACTIVE : DARK);
        entry.setOpacity(session.entryGate || admin ? 1f : .45f);
        entry.setTextTooltip(text(session.entryGate ? "is_entry" : "tooltip_entry_gate"));
        enable(spawn, admin);
        spawn.setBackgroundColor(session.startGate ? ACTIVE : DARK);
        spawn.setTextTooltip(text(session.startGate ? "tooltip_start_gate_disable" : "tooltip_start_gate_enable"));
        manual.setTextTooltip(text(hidden ? "manual_streamer" : "manual"));
        enable(copy, session.selected != null && !session.loading);
        if (session.loading) enable(bulk, false);
        enable(share, !session.loading && service.canShare(session));
        share.setBackgroundColor(session.selected != null && session.sharedOwn.contains(session.selected) ? ACTIVE : DARK);
        statusChanged();
    }

    private void collect(String address) {
        GateMetadata data = network.metadata(uiPlayer, address, session.sharedOnly);
        String id = session.localAddresses.contains(address) || address.equals(session.own) ? ""
                : data == null || data.serverId() == null ? UNKNOWN : data.serverId();
        if (!worlds.containsKey(id)) worlds.put(id, new WorldInfo(id, text("unknown_world"), network.isReady()));
        metadata.put(address, data == null ? new GateMetadata(id, null, null, null)
                : new GateMetadata(id, data.sector(), data.region(), data.biome()));
    }

    private void showWorld(boolean center) {
        List<String> addresses = new ArrayList<>(), list = new ArrayList<>();
        Map<SectorAddress, SectorMap.Gate> gates = new LinkedHashMap<>();
        for (var item : metadata.entrySet()) {
            GateMetadata data = item.getValue();
            if (!world.equals(data.serverId())) continue;
            String address = item.getKey();
            addresses.add(address);
            boolean current = session.own.equals(address);
            if (data.sector() == null || gates.containsKey(data.sector())) {
                if (!current) list.add(address);
                continue;
            }
            gates.put(data.sector(), new SectorMap.Gate(address, tooltip(address, data), color(data.region()),
                    current ? session.entryGate : service.isEntryAddress(address), current));
        }
        displayed = addresses;
        unmapped = list;
        SectorAddress origin = world.isEmpty() ? metadata.get(session.own).sector() : null;
        SectorAddress focus = origin != null ? origin : gates.keySet().stream().findFirst().orElse(null);
        map.show(new SectorLayout(origin, PluginSettings.getInstance().discoveryRadiusSectors, Server.getMaxSector()),
                gates, center ? focus : null);
        drawWorlds();
        missing.setVisible(!unmapped.isEmpty());
        var action = worldAction(displayed, session.shareable, session.sharedOwn);
        revoke = action == WorldAction.REVOKE;
        UIElement glyph = bulk.getChilds().getFirst();
        glyph.style.backgroundImage.set(AssetManager.getIcon(uiPlayer,
                revoke ? "stargate-dhd-unshare-world" : "stargate-dhd-share-world"));
        glyph.updateStyle();
        bulk.setTextTooltip(text(revoke ? "unshare_world" : "share_world"));
        enable(bulk, !UNKNOWN.equals(world) && service.hasFaction(session) && action != WorldAction.DISABLED);
    }

    enum WorldAction { DISABLED, SHARE, REVOKE }

    static WorldAction worldAction(List<String> displayed, java.util.Set<String> eligible, java.util.Set<String> shared) {
        boolean any = false;
        for (String address : displayed) {
            if (!eligible.contains(address)) continue;
            if (!shared.contains(address)) return WorldAction.SHARE;
            any = true;
        }
        return any ? WorldAction.REVOKE : WorldAction.DISABLED;
    }

    boolean localWorld() { return world.isEmpty(); }

    private void shareWorld() {
        if (!UNKNOWN.equals(world)) service.shareWorld(session, displayed, localWorld(), revoke);
    }

    private void drawWorlds() {
        sidebar.removeAllChilds();
        var entries = List.copyOf(worlds.values());
        worldPage = Math.min(worldPage, (entries.size() - 1) / ROWS);
        for (int i = 0; i < ROWS && worldPage * ROWS + i < entries.size(); i++) {
            var info = entries.get(worldPage * ROWS + i);
            String name = streamer && !GatePresentation.safeName(info.name()) ? text("unknown_world") : info.name();
            if (!info.online()) name += " · " + text("offline");
            var row = row(sidebar, name, 1, 3 + i * 43, 98, () -> {
                if (world.equals(info.serverId())) return;
                world = info.serverId();
                listPage = 0;
                showWorld(true);
                drawList();
                statusChanged();
            });
            if (world.equals(info.serverId())) row.setBackgroundColor(0x715529FF);
        }
        if (worldPage > 0) row(sidebar, "‹", 2, 448, 46, () -> { worldPage--; drawWorlds(); });
        if ((worldPage + 1) * ROWS < entries.size())
            row(sidebar, "›", 52, 448, 46, () -> { worldPage++; drawWorlds(); });
    }

    private void drawList() {
        missing.removeAllChilds();
        missing.setVisible(!unmapped.isEmpty());
        listPage = Math.min(listPage, Math.max(0, (unmapped.size() - 1) / 3));
        if (listPage > 0) row(missing, "‹", 0, 0, 6, () -> { listPage--; drawList(); });
        for (int i = 0; i < 3 && listPage * 3 + i < unmapped.size(); i++) {
            String address = unmapped.get(listPage * 3 + i);
            var button = row(missing, service.label(session, address), 7 + 29 * i, 0, 28, () -> service.select(session, address));
            if (address.equals(session.selected)) {
                button.setBorder(3);
                button.setBorderColor(GOLD);
            }
            if (marker(address) != null) {
                button.getChilds().getFirst().style.paddingLeft.set(30, Unit.Pixel);
                mark(button, address, 2, 4);
            }
            button.setTextTooltip(tooltip(address, metadata.get(address)));
        }
        if ((listPage + 1) * 3 < unmapped.size())
            row(missing, "›", 94, 0, 6, () -> { listPage++; drawList(); });
    }

    private static OZUIElement row(UIElement parent, String label, int x, int y, int width, Runnable action) {
        var row = box(parent, x, y, width, 38, action);
        row.setBackgroundColor(DARK);
        row.setBorder(1);
        row.setBorderColor(0x776547FF);
        caption(row, label, 0, 0, 100, 36, 14);
        return row;
    }

    private String tooltip(String address, GateMetadata data) {
        StringBuilder value = new StringBuilder("<align=center>").append(text("sector")).append(" ")
                .append(data.sector() == null ? text("unknown") : data.sector()).append("</align>\n\n<align=left>")
                .append(text("address")).append(" ").append(streamer ? i18n.get("tc.stargate.streamer.address_hidden", uiPlayer) : address)
                .append("\n").append(text("region")).append(" ").append(regionName(data.region()))
                .append("\n").append(text("biome")).append(" ").append(biomeName(data.biome()));
        String id = marker(address);
        if (id != null) value.append("\n").append(text(id));
        if (service.isEntryAddress(address)) value.append("\n").append(text("is_entry"));
        appendName(value, "alias", session.aliases.get(address));
        appendName(value, "personal", session.personalNames.get(address));
        return value.append("</align>").toString();
    }

    private String regionName(String name) {
        return color(name) == color(null) ? text("unknown") : text(name.toLowerCase(Locale.ROOT));
    }

    private String biomeName(String name) {
        if (name == null) return text("unknown");
        String key = name.toLowerCase(Locale.ROOT);
        return BIOMES.contains(key) ? text("biomes." + key) : text("unknown");
    }

    private static final java.util.Set<String> BIOMES = java.util.Set.of(
            "grass", "flowermeadow", "forestdeciduous", "forestconiferous", "stonefield", "forestdead",
            "fernmeadow", "flowermeadow2", "bushmeadow", "tundra", "taiga", "taiga2", "taigasnow",
            "taigadead", "frozenfield", "snowfield", "arid", "aridforestpine", "savannah", "desert",
            "lushdesert", "dryfield", "cottonfield");

    private void appendName(StringBuilder value, String key, String name) {
        if (name != null && (!streamer || GatePresentation.safeName(name)))
            value.append("\n").append(i18n.get("tc.stargate.map." + key, uiPlayer)).append(" ").append(name.replace('<', '‹').replace('>', '›'));
    }

    static int color(String region) {
        return switch (region == null ? "" : region.toLowerCase(Locale.ROOT)) {
            case "default" -> 0x286649FF;
            case "ocean" -> 0x265A99FF;
            case "dry" -> 0x936528FF;
            case "snow" -> 0x506D84FF;
            case "_volcanic" -> 0x903A33FF;
            default -> 0x60596AFF;
        };
    }

    @Override void updateDiscovery() {
        refreshDiscovery();
        statusChanged();
    }

    private void refreshDiscovery() {
        available = service.hasDiscoveryTargets(session);
        discover.setTextTooltip(text(session.cooldown > System.currentTimeMillis() ? "cooldown"
                : available ? "discover" : "discover_unavailable"));
    }

    @Override void statusChanged() {
        var view = network.gateView(session.gateId);
        for (int i = 0; i < locks.length; i++)
            locks[i].setBackgroundColor(view.ready() && ("OPEN".equals(view.state()) || i < view.chevrons())
                    ? 0xAA732AFF : DARK);
        boolean idle = !session.loading && view.ready() && "IDLE".equals(view.state());
        if (idle && !wasIdle) refreshDiscovery();
        wasIdle = idle;
        enable(manual, idle && !StargatePlayerPluginSettings.streamerMode(uiPlayer));
        enable(dial, idle && service.canDial(session));
        enable(discover, idle && world.isEmpty() && available);
        countdown();
    }

    void countdown() {
        long end = network.closingAtNanos(session.gateId);
        long remaining = end == 0 ? 0 : Math.max(0, (end - System.nanoTime() + 999999999L) / 1000000000L);
        if (remaining == seconds) return;
        seconds = remaining;
        time.setFontColor(countdownColor(seconds));
        time.setText(seconds == 0 ? "—" : Long.toString(seconds));
    }

    static int countdownColor(long seconds) {
        return seconds > 0 && seconds <= 10 ? 0xFF5151FF : 0xFFFFFFFF;
    }

    private static void enable(UIElement button, boolean enabled) {
        button.setClickable(enabled);
        button.setOpacity(enabled ? 1f : .42f);
    }
}
