package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiGraphicsExtractor.class)
public interface AccessorMixinGuiGraphicsExtractor {

    @Accessor("guiRenderState") GuiRenderState get_guiRenderState_Persephone();

    @Accessor("mouseSuppressed") boolean is_mouseSuppressed_Persephone();

    @Accessor("mouseSuppressed") void set_mouseSuppressed_Persephone(boolean suppressed);

    @Accessor("hoveredTextStyle") void set_hoveredTextStyle_Persephone(@Nullable Style style);

    @Accessor("clickableTextStyle") void set_clickableTextStyle_Persephone(@Nullable Style style);

    @Accessor("preeditOverlay") void set_preeditOverlay_Persephone(@Nullable Renderable preeditOverlay);

}
