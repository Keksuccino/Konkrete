package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.Persephone;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;
import org.jetbrains.annotations.NotNull;

/**
 * Brings the parts from {@link HudParts#add} into the HUD. Like every other mod, this uses a layer of NeoForge, so mods that work with these layers also work with the parts.
 */
public final class NeoForgeHudLayer {

    private NeoForgeHudLayer() {
    }

    public static void register(@NotNull IEventBus eventBus) {
        eventBus.addListener(RegisterHudLayersEvent.class, event -> event.registerBelow(VanillaHudLayers.CHAT, Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "parts"), HudHooks::drawAddedParts));
    }

}
