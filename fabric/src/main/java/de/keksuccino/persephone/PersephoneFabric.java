package de.keksuccino.persephone;

import de.keksuccino.persephone.networking.FabricNetworking;
import net.fabricmc.api.ModInitializer;

public class PersephoneFabric implements ModInitializer {
    
    @Override
    public void onInitialize() {

        Persephone.init();

        FabricNetworking.init();

    }

}
