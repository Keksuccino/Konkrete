package de.keksuccino.persephone.rendering;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Gets added to {@link GuiGraphicsExtractor} by a mixin. Use {@link GuiMouse} instead of this.
 */
@ApiStatus.Internal
public interface GuiMouseOverrideHolder {

    @Nullable
    GuiMouseOverride getMouseOverride_Persephone();

    void setMouseOverride_Persephone(@Nullable GuiMouseOverride override);

}
