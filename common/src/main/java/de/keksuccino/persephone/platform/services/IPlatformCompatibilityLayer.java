package de.keksuccino.persephone.platform.services;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * What the client shows differently on every mod loader. Reachable through {@link de.keksuccino.persephone.platform.Services#COMPAT}, and only works on the client.
 */
public interface IPlatformCompatibilityLayer {

    /**
     * Returns the lines that the title screen shows in its bottom left corner, from top to bottom. On Fabric, that's one line like {@code Minecraft 26.4 (Modded)}. On NeoForge, there is one for
     * Minecraft and one for NeoForge, like {@code NeoForge 26.4.0 (5 mods)}. The lines in the bottom right corner are not part of this.
     *
     * <p>Parts of them are in the language of the user, so ask again after the resources got reloaded.</p>
     */
    @NotNull
    List<Component> getTitleScreenBrandingLines();

}
