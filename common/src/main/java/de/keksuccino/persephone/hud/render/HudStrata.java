package de.keksuccino.persephone.hud.render;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * All layers of a {@link net.minecraft.client.renderer.state.gui.GuiRenderState}. A mixin adds this to the vanilla class.
 */
@ApiStatus.Internal
public interface HudStrata {

    /**
     * Returns the real list of vanilla, where the first one is at the bottom. So changes have an effect.
     */
    @NotNull
    List<HudStratum> getStrata_Persephone();

    void nextStratum_Persephone();

    /**
     * Returns the index of the first layer that is above the blur of a screen, or {@link Integer#MAX_VALUE} if there is no blur.
     */
    int getFirstStratumAfterBlur_Persephone();

    void setFirstStratumAfterBlur_Persephone(int index);

}
