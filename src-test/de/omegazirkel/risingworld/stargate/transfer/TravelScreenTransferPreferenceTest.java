package de.omegazirkel.risingworld.stargate.transfer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.google.gson.JsonObject;

import de.omegazirkel.risingworld.stargate.ui.TravelScreenMode;

public class TravelScreenTransferPreferenceTest {
    @Test
    public void usesTheExplicitDepartureMode() {
        var incoming = new JsonObject();
        incoming.addProperty("travelScreenEnabled", true);

        for (TravelScreenMode mode : TravelScreenMode.values()) {
            incoming.addProperty("travelScreenMode", mode.name());
            assertEquals(mode, TransferService.incomingTravelScreenMode(incoming));
        }
    }

    @Test
    public void readsOlderTransfersAndToleratesAnUnknownMode() {
        var incoming = new JsonObject();
        assertEquals(TravelScreenMode.OFF, TransferService.incomingTravelScreenMode(incoming));
        incoming.addProperty("travelScreenEnabled", false);
        assertEquals(TravelScreenMode.OFF, TransferService.incomingTravelScreenMode(incoming));
        incoming.addProperty("travelScreenEnabled", true);
        assertEquals(TravelScreenMode.VIDEO, TransferService.incomingTravelScreenMode(incoming));
        incoming.addProperty("travelScreenMode", "UNKNOWN");
        assertEquals(TravelScreenMode.VIDEO, TransferService.incomingTravelScreenMode(incoming));
    }
}
