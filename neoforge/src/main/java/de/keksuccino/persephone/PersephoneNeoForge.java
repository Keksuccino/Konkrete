package de.keksuccino.persephone;

import de.keksuccino.persephone.hud.NeoForgeHudLayer;
import de.keksuccino.persephone.networking.NeoForgeNetworking;
import de.keksuccino.persephone.platform.Services;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(Persephone.MOD_ID)
public class PersephoneNeoForge {

    public PersephoneNeoForge(IEventBus eventBus) {

        Persephone.init();

        NeoForgeNetworking.init(eventBus);

        if (Services.PLATFORM.isOnClient()) NeoForgeHudLayer.register(eventBus);

    }

}