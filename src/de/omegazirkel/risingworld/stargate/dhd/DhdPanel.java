package de.omegazirkel.risingworld.stargate.dhd;

import de.omegazirkel.risingworld.tools.ui.BasePluginOverlay;
import net.risingworld.api.objects.Player;

abstract class DhdPanel extends BasePluginOverlay {
    DhdPanel(Player player) { super(player, ignored -> { }); }
    abstract void update();
    abstract void updateDiscovery();
    void statusChanged() { update(); }
    void dismiss() { super.close(); }
}
