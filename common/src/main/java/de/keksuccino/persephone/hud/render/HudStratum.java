package de.keksuccino.persephone.hud.render;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * One layer of the GUI, see {@link net.minecraft.client.gui.GuiGraphicsExtractor#nextStratum()}. Everything in it gets drawn above the layers before it. A mixin adds this to the vanilla class.
 */
@ApiStatus.Internal
public interface HudStratum {

    /**
     * Returns the part that everything in this layer belongs to, or NULL if nobody changes it.
     */
    @Nullable
    Object getOwner_Persephone();

    void setOwner_Persephone(@Nullable Object owner);

    /**
     * Returns how everything in this layer has to change when it gets drawn, or NULL if it stays as it is.
     */
    @Nullable
    PartTransform getTransform_Persephone();

    void setTransform_Persephone(@Nullable PartTransform transform);

    /**
     * Gets called when something above the lowest node of this layer gets created. Vanilla puts things there that overlap with others.
     */
    void markAsUsed_Persephone();

    boolean isEmpty_Persephone();

}
