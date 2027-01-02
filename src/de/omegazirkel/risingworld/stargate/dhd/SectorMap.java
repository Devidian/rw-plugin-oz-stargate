package de.omegazirkel.risingworld.stargate.dhd;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import de.omegazirkel.risingworld.stargate.sector.SectorAddress;
import de.omegazirkel.risingworld.tools.ui.OZUIElement;
import net.risingworld.api.events.player.ui.PlayerUIZoomViewChangeEvent;
import net.risingworld.api.ui.UIElement;
import net.risingworld.api.ui.UIZoomView;
import net.risingworld.api.ui.style.Overflow;
import net.risingworld.api.ui.style.Pivot;
import static de.omegazirkel.risingworld.stargate.dhd.SectorLayout.*;

/** Only visible cells have native elements. Pan events operate solely on the authorized snapshot. */
final class SectorMap {
    record Gate(String address, String tooltip, int color, boolean entry, boolean current) {}
    private record Cell(Gate gate, UIElement element, UIElement tile) {}
    final UIZoomView view = new UIZoomView(2 * ORIGIN, 2 * ORIGIN);
    private final Map<SectorAddress, Cell> cells = new HashMap<>();
    private final SectorOverlay overlay;
    private final Consumer<String> select;
    private Map<SectorAddress, Gate> gates = Map.of();
    private SectorLayout layout;
    private Window window;
    private String selected;

    SectorMap(SectorOverlay overlay, Consumer<String> select) {
        this.overlay = overlay;
        this.select = select;
        view.style.overflow.set(Overflow.Hidden);
        view.setClampToContent(false);
        view.setPanEnabled(true);
        view.setZoomEnabled(true);
        view.setZoomLimits(.75f, 2.5f);
        view.setBackgroundColor(0x101D23FF);
    }

    void show(SectorLayout next, Map<SectorAddress, Gate> snapshot, SectorAddress center) {
        if (!next.equals(layout)) {
            view.removeAllChilds();
            cells.clear();
            layout = next;
        }
        gates = snapshot;
        if (center != null || window == null) {
            float x = center == null ? ORIGIN : left(center.x());
            float y = center == null ? ORIGIN : top(center.z());
            view.setView(x, y, 1);
            window = Window.around(x, y, overlay.initialWidth(), overlay.initialHeight());
        }
        render();
    }

    void change(PlayerUIZoomViewChangeEvent event) {
        if (event.getUIElement() != view || layout == null) return;
        Window next = Window.around(event.getCenterX(), event.getCenterY(),
                event.getVisibleMaxX() - event.getVisibleMinX(), event.getVisibleMaxY() - event.getVisibleMinY());
        if (!next.equals(window)) {
            window = next;
            render();
        }
    }

    void select(String address) {
        if (Objects.equals(address, selected)) return;
        for (Cell cell : cells.values()) {
            Gate gate = cell.gate();
            if (gate != null && (gate.address().equals(selected) || gate.address().equals(address)))
                border(cell.tile(), gate, address);
        }
        selected = address;
    }

    private void render() {
        cells.entrySet().removeIf(entry -> {
            SectorAddress p = entry.getKey();
            if (p.x() >= window.left() && p.x() <= window.right() && p.z() >= window.bottom()
                    && p.z() <= window.top() && Objects.equals(entry.getValue().gate(), gates.get(p))
                    && (gates.containsKey(p) || layout.inside(p.x(), p.z()))) return false;
            view.removeChild(entry.getValue().element());
            return true;
        });
        for (int x = window.left(); x <= window.right(); x++) {
            for (int z = window.bottom(); z <= window.top(); z++) {
                SectorAddress p = new SectorAddress(x, z);
                Gate gate = gates.get(p);
                if (cells.containsKey(p) || (gate == null && !layout.inside(x, z))) continue;
                Cell cell = cell(p, gate);
                view.addChild(cell.element());
                cells.put(p, cell);
            }
        }
    }

    private Cell cell(SectorAddress p, Gate gate) {
        OZUIElement tile = new OZUIElement();
        tile.setAbsolute();
        tile.setPivot(Pivot.MiddleCenter);
        UIElement field = new UIElement();
        field.setPickable(false);
        field.setPivot(Pivot.MiddleCenter);
        field.setPosition(left(p.x()), top(p.z()), false);
        field.setSize(STEP, STEP, false);
        tile.setPosition(50, 50, true);
        field.addChild(tile);
        tile.setSize(68, 68, false);
        tile.setBackgroundColor(gate == null ? 0x41494EFF : gate.color());
        tile.setBorderEdgeRadius(5, false);
        tile.setTextTooltip(gate == null ? overlay.text("unknown_sector") : gate.tooltip());
        tile.setPickable(true);
        tile.setClickable(gate != null && !gate.current());
        if (gate != null) {
            border(tile, gate, selected);
            if (!gate.current()) {
                tile.setHoverBorderColor(0xFFFFFFFF);
                tile.setClickAction(event -> select.accept(gate.address()));
            }
            overlay.mark(tile, gate.address(), -9, -12);
            if (gate.entry()) overlay.star(tile);
        }
        String caption = gate == null ? "?" : p.x() + "," + p.z();
        SectorOverlay.caption(tile, caption, 0, 0, 100, 68, gate == null ? 20 : caption.length() > 7 ? 10 : 14)
                .style.height.set(100, net.risingworld.api.ui.style.Unit.Percent);
        if (layout.inside(p.x(), p.z())) {
            for (int sign : new int[]{-1, 1}) {
                if (!layout.inside(p.x() + sign, p.z())) edge(field, sign, true);
                if (!layout.inside(p.x(), p.z() + sign)) edge(field, -sign, false);
            }
        }
        return new Cell(gate, field, tile);
    }

    private static void border(UIElement tile, Gate gate, String selected) {
        boolean target = gate.address().equals(selected);
        tile.setBorder(target || gate.current() ? 3 : 1);
        tile.setBorderColor(gate.current() ? 0x52E7FFFF : target ? 0xFFD35BFF : 0x99A8B8FF);
    }

    private static void edge(UIElement field, int sign, boolean vertical) {
        int edge = sign < 0 ? 1 : STEP - 1;
        for (int offset = 10; offset < STEP; offset += 20) {
            UIElement dash = new UIElement();
            dash.setPickable(false);
            dash.setPivot(Pivot.MiddleCenter);
            dash.setPosition(vertical ? edge : offset, vertical ? offset : edge, false);
            dash.setSize(vertical ? 2 : 12, vertical ? 12 : 2, false);
            dash.setBackgroundColor(0xE7BA58FF);
            field.addChild(dash);
        }
    }
}
