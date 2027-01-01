package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.Persephone;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.resources.Identifier;

/**
 * Brings the parts from {@link HudParts#add} into the HUD. Like every other mod, this uses a layer of Fabric API, so mods that work with these layers also work with the parts.
 */
public final class FabricHudLayer {

    private FabricHudLayer() {
    }

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "parts"), HudHooks::drawAddedParts);
    }

}
