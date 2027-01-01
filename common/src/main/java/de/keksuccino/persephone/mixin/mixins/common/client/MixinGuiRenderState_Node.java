package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.hud.render.HudStratum;
import de.keksuccino.persephone.hud.render.PartTransform;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(targets = "net.minecraft.client.renderer.state.gui.GuiRenderState$Node")
public class MixinGuiRenderState_Node implements HudStratum {

    @Shadow @Nullable public List<GuiElementRenderState> elementStates;
    @Shadow @Nullable public List<GuiElementRenderState> glyphStates;
    @Shadow @Nullable public List<GuiItemRenderState> itemStates;
    @Shadow @Nullable public List<GuiTextRenderState> textStates;
    @Shadow @Nullable public List<PictureInPictureRenderState> picturesInPictureStates;

    // Only the lowest node of every stratum uses these
    @Unique @Nullable private Object owner_Persephone;
    @Unique @Nullable private PartTransform transform_Persephone;
    @Unique private boolean hasNodeAbove_Persephone;

    // The field with the node above has a private type, so this remembers it when that node gets created
    @Inject(method = "<init>", at = @At("TAIL"))
    private void after_init_Persephone(@Coerce @Nullable Object parent, CallbackInfo info) {
        if (parent != null) ((HudStratum)parent).markAsUsed_Persephone();
    }

    @Unique
    @Override
    @Nullable
    public Object getOwner_Persephone() {
        return this.owner_Persephone;
    }

    @Unique
    @Override
    public void setOwner_Persephone(@Nullable Object owner) {
        this.owner_Persephone = owner;
    }

    @Unique
    @Override
    @Nullable
    public PartTransform getTransform_Persephone() {
        return this.transform_Persephone;
    }

    @Unique
    @Override
    public void setTransform_Persephone(@Nullable PartTransform transform) {
        this.transform_Persephone = transform;
    }

    @Unique
    @Override
    public void markAsUsed_Persephone() {
        this.hasNodeAbove_Persephone = true;
    }

    @Unique
    @Override
    public boolean isEmpty_Persephone() {
        return !this.hasNodeAbove_Persephone && (this.elementStates == null) && (this.glyphStates == null) && (this.itemStates == null) && (this.textStates == null) && (this.picturesInPictureStates == null);
    }

}
