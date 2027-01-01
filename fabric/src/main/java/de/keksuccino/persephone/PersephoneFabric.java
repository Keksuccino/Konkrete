package de.keksuccino.persephone;

import de.keksuccino.persephone.hud.FabricHudLayer;
import de.keksuccino.persephone.networking.FabricNetworking;
import de.keksuccino.persephone.platform.Services;
import net.fabricmc.api.ModInitializer;

public class PersephoneFabric implements ModInitializer {
    
    @Override
    public void onInitialize() {

        Persephone.init();

        FabricNetworking.init();

        if (Services.PLATFORM.isOnClient()) FabricHudLayer.register();

    }

}
