package com.definitivetowns.jmaddon;

import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.event.MappingEvent;
import journeymap.api.v2.common.JourneyMapPlugin;
import journeymap.api.v2.common.event.ClientEventRegistry;

/** Found by JourneyMap through the annotation; gives us the client API. */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class ClaimsJourneyMapPlugin implements IClientPlugin {

    @Override
    public String getModId() {
        return DtJourneyMapAddon.MOD_ID;
    }

    @Override
    public void initialize(IClientAPI api) {
        ClaimOverlays.setApi(api);
        ClientEventRegistry.MAPPING_EVENT.subscribe(DtJourneyMapAddon.MOD_ID, event -> {
            if (event.getStage() == MappingEvent.Stage.MAPPING_STARTED) ClaimOverlays.redraw();
        });
        DtJourneyMapAddon.LOG.info("JourneyMap claims overlay ready");
    }
}
