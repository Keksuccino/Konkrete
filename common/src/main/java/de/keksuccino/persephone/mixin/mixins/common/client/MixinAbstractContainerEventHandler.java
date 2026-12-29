package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.rendering.widget.NavigableWidget;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerEventHandler.class)
public abstract class MixinAbstractContainerEventHandler {

    /** @reason Listeners that aren't focusable never get the focus, see {@link NavigableWidget}. The one that has it right now keeps it. */
    @Inject(method = "setFocused(Lnet/minecraft/client/gui/components/events/GuiEventListener;)V", at = @At("HEAD"), cancellable = true)
    private void cancel_setFocused_Persephone(@Nullable GuiEventListener focused, CallbackInfo info) {
        if ((focused instanceof NavigableWidget widget) && !widget.isFocusable()) info.cancel();
    }

}
