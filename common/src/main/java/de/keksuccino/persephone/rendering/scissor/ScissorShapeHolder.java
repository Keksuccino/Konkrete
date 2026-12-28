package de.keksuccino.persephone.rendering.scissor;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Gets added to {@link ScreenRectangle} by a mixin. Use {@link ScissorShapes} instead of this.
 */
@ApiStatus.Internal
public interface ScissorShapeHolder {

    @Nullable
    ScissorShape getScissorShape_Persephone();

    void setScissorShape_Persephone(@Nullable ScissorShape shape);

}
