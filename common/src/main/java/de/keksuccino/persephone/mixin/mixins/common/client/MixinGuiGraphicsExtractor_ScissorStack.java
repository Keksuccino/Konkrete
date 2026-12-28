package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.rendering.scissor.ScissorShape;
import de.keksuccino.persephone.rendering.scissor.ScissorShapes;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Deque;
import java.util.Iterator;

@Mixin(targets = "net.minecraft.client.gui.GuiGraphicsExtractor$ScissorStack")
public class MixinGuiGraphicsExtractor_ScissorStack {

    @Shadow @Final private Deque<ScreenRectangle> stack;

    /** @reason A scissor inside of a rotated scissor only shows what both of them show, so the shape of the outer one has to get passed on. */
    @Inject(method = "push", at = @At("RETURN"))
    private void after_push_Persephone(ScreenRectangle rectangle, CallbackInfo info) {
        // Vanilla pushes a new rectangle, or a shared empty one if nothing is visible, which must never get a shape
        ScreenRectangle pushed = this.stack.peekLast();
        if ((pushed == null) || (pushed == rectangle) || (pushed == ScreenRectangle.empty())) return;
        Iterator<ScreenRectangle> fromInnermost = this.stack.descendingIterator();
        fromInnermost.next();
        ScreenRectangle outer = fromInnermost.hasNext() ? fromInnermost.next() : null;
        ScissorShape shape = ScissorShape.intersect(ScissorShapes.getShape(outer), ScissorShapes.getShape(rectangle));
        if (shape != null) ScissorShapes.setShape(pushed, shape);
    }

    /** @reason The rectangle of a rotated scissor is bigger than what it really shows. */
    @Inject(method = "containsPoint", at = @At("RETURN"), cancellable = true)
    private void after_containsPoint_Persephone(int x, int y, CallbackInfoReturnable<Boolean> info) {
        if (!info.getReturnValueZ()) return;
        ScissorShape shape = ScissorShapes.getShape(this.stack.peekLast());
        if ((shape != null) && !shape.contains(x, y)) info.setReturnValue(false);
    }

}
