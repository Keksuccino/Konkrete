package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.persephone.hud.HudHooks;
import de.keksuccino.persephone.rendering.GuiMouse;
import de.keksuccino.persephone.rendering.GuiMouseOverride;
import de.keksuccino.persephone.rendering.GuiMouseOverrideHolder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import org.joml.Vector2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import java.util.function.Consumer;

@Mixin(targets = "net.minecraft.client.gui.GuiGraphicsExtractor$RenderingTextCollector")
public class MixinGuiGraphicsExtractor_RenderingTextCollector {

    /** @reason The search for links under the mouse already applies the pose of the text, so it needs the position on the screen and not the one that widgets see, see {@link GuiMouse}. */
    @WrapOperation(method = "accept(Lnet/minecraft/client/gui/TextAlignment;IILnet/minecraft/client/gui/ActiveTextCollector$Parameters;Lnet/minecraft/util/FormattedCharSequence;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;mouseX()I"))
    private int wrap_mouseX_in_accept_Persephone(GuiGraphicsExtractor graphics, Operation<Integer> original) {
        return hasVisibleOverride_Persephone(graphics) ? Mth.floor(((GuiMouseOverrideHolder)graphics).getMouseOverride_Persephone().screenX()) : original.call(graphics);
    }

    /** @reason Same as for the X coordinate. */
    @WrapOperation(method = "accept(Lnet/minecraft/client/gui/TextAlignment;IILnet/minecraft/client/gui/ActiveTextCollector$Parameters;Lnet/minecraft/util/FormattedCharSequence;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;mouseY()I"))
    private int wrap_mouseY_in_accept_Persephone(GuiGraphicsExtractor graphics, Operation<Integer> original) {
        return hasVisibleOverride_Persephone(graphics) ? Mth.floor(((GuiMouseOverrideHolder)graphics).getMouseOverride_Persephone().screenY()) : original.call(graphics);
    }

    /** @reason Text in the HUD can be at another place than where its code draws it, see {@link HudHooks}. */
    @WrapOperation(method = "accept(Lnet/minecraft/client/gui/TextAlignment;IILnet/minecraft/client/gui/ActiveTextCollector$Parameters;Lnet/minecraft/util/FormattedCharSequence;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/ActiveTextCollector;findElementUnderCursor(Lnet/minecraft/client/renderer/state/gui/GuiTextRenderState;FFLjava/util/function/Consumer;)V"))
    private void wrap_findElementUnderCursor_in_accept_Persephone(GuiTextRenderState text, float mouseX, float mouseY, Consumer<Style> output, Operation<Void> original) {
        Vector2f mouse = new Vector2f(mouseX, mouseY);
        if (HudHooks.beforeHoverCheck(mouse)) original.call(text, mouse.x, mouse.y, output);
    }

    @Unique
    private static boolean hasVisibleOverride_Persephone(GuiGraphicsExtractor graphics) {
        GuiMouseOverride override = ((GuiMouseOverrideHolder)graphics).getMouseOverride_Persephone();
        return (override != null) && !((AccessorMixinGuiGraphicsExtractor)graphics).is_mouseSuppressed_Persephone();
    }

}
