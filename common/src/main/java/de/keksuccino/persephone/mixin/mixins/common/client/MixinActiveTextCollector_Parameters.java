package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import de.keksuccino.persephone.rendering.scissor.ScissorShapes;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ActiveTextCollector.Parameters.class)
public class MixinActiveTextCollector_Parameters {

    @Shadow @Final private Matrix3x2fc pose;
    @Shadow @Final private float opacity;
    @Shadow @Final @Nullable private ScreenRectangle scissor;

    /** @reason Labels that are too long for their button scroll in a scissor of their own, which has the same problem in rotated poses as the normal ones, see {@link MixinGuiGraphicsExtractor}. */
    @WrapMethod(method = "withScissor(IIII)Lnet/minecraft/client/gui/ActiveTextCollector$Parameters;")
    private ActiveTextCollector.Parameters wrap_withScissor_Persephone(int left, int right, int top, int bottom, Operation<ActiveTextCollector.Parameters> original) {
        ScreenRectangle transformed = ScissorShapes.transform(this.pose, left, top, right, bottom);
        if ((transformed == null) && (ScissorShapes.getShape(this.scissor) == null)) return original.call(left, right, top, bottom);
        ScreenRectangle inner = (transformed != null) ? transformed : new ScreenRectangle(left, top, right - left, bottom - top).transformAxisAligned(this.pose);
        return new ActiveTextCollector.Parameters(this.pose, this.opacity, ScissorShapes.intersect(this.scissor, inner));
    }

}
