package de.keksuccino.persephone.platform.services;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.List;

public interface IPlatformCompatibilityLayer {

    /**
     * Returns the lines that the title screen shows in its bottom left corner, from top to bottom. The lines in the bottom right corner are not part of this.
     */
    @NotNull
    List<Component> getTitleScreenBrandingLines();

}
