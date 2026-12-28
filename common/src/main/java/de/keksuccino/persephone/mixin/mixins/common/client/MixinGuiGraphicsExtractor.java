package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import de.keksuccino.persephone.rendering.GuiMouse;
import de.keksuccino.persephone.rendering.GuiMouseOverride;
import de.keksuccino.persephone.rendering.GuiMouseOverrideHolder;
import de.keksuccino.persephone.rendering.GuiShaderColor;
import de.keksuccino.persephone.rendering.TooltipBlocker;
import de.keksuccino.persephone.rendering.scissor.ScissorShapes;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(GuiGraphicsExtractor.class)
public class MixinGuiGraphicsExtractor implements GuiMouseOverrideHolder {

    @Shadow @Final private Matrix3x2fStack pose;

    @Unique @Nullable private GuiMouseOverride mouseOverride_Persephone;
    // The override that was active when the tooltip that gets drawn right now got set
    @Unique @Nullable private GuiMouseOverride tooltipMouseOverride_Persephone;

    /** @reason Makes it possible to render widgets with another mouse position, see {@link GuiMouse}. Without an override, or while vanilla hides the mouse, nothing changes. */
    @ModifyExpressionValue(method = "mouseX", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;mouseX:I"))
    private int modify_mouseX_Persephone(int mouseX) {
        return (this.mouseOverride_Persephone == null) ? mouseX : this.mouseOverride_Persephone.mouseX();
    }

    /** @reason Same as for the X coordinate. */
    @ModifyExpressionValue(method = "mouseY", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;mouseY:I"))
    private int modify_mouseY_Persephone(int mouseY) {
        return (this.mouseOverride_Persephone == null) ? mouseY : this.mouseOverride_Persephone.mouseY();
    }

    /** @reason Widgets ask with the mouse position they see, but scissors are in the coordinates of the screen. */
    @WrapMethod(method = "containsPointInScissor")
    private boolean wrap_containsPointInScissor_Persephone(int x, int y, Operation<Boolean> original) {
        GuiMouseOverride override = this.mouseOverride_Persephone;
        if (override == null) return original.call(x, y);
        return original.call(override.toScreenX(x, y), override.toScreenY(x, y));
    }

    /**
     * @reason Vanilla only transforms two corners of the scissor. In a rotated pose, that's the wrong rectangle, and in a mirrored one, it's a rectangle with a negative size, which hides everything.
     * Poses that only move and scale, which is all that vanilla itself uses with scissors, don't change.<br>
     * This replaces the finished rectangle and not the call that transforms it, because other mods can fix that call too, and their rectangle wouldn't have the shape that {@link ScissorShapes} needs.
     */
    @ModifyArg(method = "enableScissor", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor$ScissorStack;push(Lnet/minecraft/client/gui/navigation/ScreenRectangle;)V"))
    private ScreenRectangle modify_rectangle_in_enableScissor_Persephone(ScreenRectangle rectangle, @Local(argsOnly = true, ordinal = 0) int left, @Local(argsOnly = true, ordinal = 1) int top, @Local(argsOnly = true, ordinal = 2) int right, @Local(argsOnly = true, ordinal = 3) int bottom) {
        ScreenRectangle transformed = ScissorShapes.transform(this.pose, left, top, right, bottom);
        return (transformed != null) ? transformed : rectangle;
    }

    /** @reason Tints textures, see {@link GuiShaderColor}. */
    @ModifyArg(method = "innerBlit(Lnet/minecraft/client/gui/GuiPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIFFFFI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/BlitRenderState;<init>(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/client/gui/render/TextureSetup;Lorg/joml/Matrix3x2f;IIIIFFFFILnet/minecraft/client/gui/navigation/ScreenRectangle;)V"), index = 11)
    private int modify_color_in_innerBlit_Persephone(int color) {
        return GuiShaderColor.apply(color);
    }

    /** @reason Tints textures, see {@link GuiShaderColor}. */
    @ModifyArg(method = "innerTiledBlit(Lnet/minecraft/client/gui/GuiPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIIIFFFFI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/TiledBlitRenderState;<init>(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/client/gui/render/TextureSetup;Lorg/joml/Matrix3x2f;IIIIIIFFFFILnet/minecraft/client/gui/navigation/ScreenRectangle;)V"), index = 13)
    private int modify_color_in_innerTiledBlit_Persephone(int color) {
        return GuiShaderColor.apply(color);
    }

    /** @reason Blocks tooltips, see {@link TooltipBlocker}. All methods that set a tooltip for later end up in this one. */
    @Inject(method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;ZI)V", at = @At("HEAD"), cancellable = true)
    private void cancel_setTooltipForNextFrameInternal_Persephone(Font font, List<ClientTooltipComponent> lines, int x, int y, ClientTooltipPositioner positioner, @Nullable Identifier style, boolean replaceExisting, int linesBeforeExtraSpace, CallbackInfo info) {
        if (TooltipBlocker.isBlocked()) info.cancel();
    }

    /** @reason Vanilla draws tooltips later, when the pose of their widget isn't active anymore. This remembers which mouse position the widget saw, so the tooltip still shows up next to the mouse, see {@link GuiMouse}. */
    @WrapOperation(method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;ZI)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;deferredTooltip:Ljava/lang/Runnable;", opcode = Opcodes.PUTFIELD))
    private void wrap_deferredTooltip_in_setTooltipForNextFrameInternal_Persephone(GuiGraphicsExtractor instance, Runnable tooltip, Operation<Void> original) {
        GuiMouseOverride override = this.mouseOverride_Persephone;
        if (override == null) {
            original.call(instance, tooltip);
            return;
        }
        original.call(instance, (Runnable)() -> {
            this.tooltipMouseOverride_Persephone = override;
            try {
                tooltip.run();
            } finally {
                this.tooltipMouseOverride_Persephone = null;
            }
        });
    }

    /** @reason Moves tooltips from the position their widget saw to the one that belongs to the current pose. Nothing changes if both are the same, like for whole screens in a scaled pose, which draw their tooltips themselves. */
    @WrapMethod(method = "tooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;I)V")
    private void wrap_tooltip_Persephone(Font font, List<ClientTooltipComponent> lines, int x, int y, ClientTooltipPositioner positioner, @Nullable Identifier style, int linesBeforeExtraSpace, Operation<Void> original) {
        GuiMouseOverride source = this.tooltipMouseOverride_Persephone;
        GuiMouseOverride target = this.mouseOverride_Persephone;
        if ((source == null) || (source == target)) {
            original.call(font, lines, x, y, positioner, style, linesBeforeExtraSpace);
            return;
        }
        int screenX = source.toScreenX(x, y);
        int screenY = source.toScreenY(x, y);
        original.call(font, lines, (target != null) ? target.toLocalX(screenX, screenY) : screenX, (target != null) ? target.toLocalY(screenX, screenY) : screenY, positioner, style, linesBeforeExtraSpace);
    }

    /** @reason Blocks tooltips, see {@link TooltipBlocker}. This one draws a tooltip directly. */
    @Inject(method = "tooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;I)V", at = @At("HEAD"), cancellable = true)
    private void cancel_tooltip_Persephone(Font font, List<ClientTooltipComponent> lines, int x, int y, ClientTooltipPositioner positioner, @Nullable Identifier style, int linesBeforeExtraSpace, CallbackInfo info) {
        if (TooltipBlocker.isBlocked()) info.cancel();
    }

    @Unique
    @Nullable
    @Override
    public GuiMouseOverride getMouseOverride_Persephone() {
        return this.mouseOverride_Persephone;
    }

    @Unique
    @Override
    public void setMouseOverride_Persephone(@Nullable GuiMouseOverride override) {
        this.mouseOverride_Persephone = override;
    }

}
