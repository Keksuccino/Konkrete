package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.rendering.scissor.ScissorShape;
import de.keksuccino.persephone.rendering.scissor.ScissorShapeHolder;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * The shape is no component of the record, so {@code equals}, {@code hashCode} and the constructors stay the same, and every new rectangle starts without one.
 */
@Mixin(ScreenRectangle.class)
public class MixinScreenRectangle implements ScissorShapeHolder {

    @Unique @Nullable private ScissorShape scissorShape_Persephone;

    @Unique
    @Nullable
    @Override
    public ScissorShape getScissorShape_Persephone() {
        return this.scissorShape_Persephone;
    }

    @Unique
    @Override
    public void setScissorShape_Persephone(@Nullable ScissorShape shape) {
        this.scissorShape_Persephone = shape;
    }

}
