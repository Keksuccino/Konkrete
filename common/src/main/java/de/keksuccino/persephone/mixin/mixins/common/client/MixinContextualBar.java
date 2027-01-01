package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.gui.contextualbar.ContextualBar;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Empty on purpose, see {@link MixinHudClasses}. Interfaces need an own mixin.
 */
@Mixin(ContextualBar.class)
public interface MixinContextualBar {
}
