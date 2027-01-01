package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.persephone.rendering.overlay.OverlayHooks;
import de.keksuccino.persephone.rendering.widget.NavigableWidget;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.ArrayList;
import java.util.List;

@Mixin(Screen.class)
public abstract class MixinScreen {

    // Only TRUE while the screen looks for the next listener that gets the focus. Everything else, like clicks and rendering, always needs all listeners.
    @Unique private boolean navigating_Persephone = false;

    // No class in the target, because vanilla calls the method of the super class here, and NeoForge the one of the screen
    @WrapOperation(method = {"keyPressed", "setInitialFocus()V"}, at = @At(value = "INVOKE", target = "nextFocusPath(Lnet/minecraft/client/gui/navigation/FocusNavigationEvent;)Lnet/minecraft/client/gui/ComponentPath;"))
    private ComponentPath wrap_nextFocusPath_Persephone(Screen instance, FocusNavigationEvent event, Operation<ComponentPath> original) {
        this.navigating_Persephone = true;
        try {
            return original.call(instance, event);
        } finally {
            this.navigating_Persephone = false;
        }
    }

    // Everything that moves the focus without a click ends up in this method
    @Inject(method = "changeFocus", at = @At("HEAD"))
    private void before_changeFocus_Persephone(ComponentPath path, CallbackInfo info) {
        OverlayHooks.onScreenFocusChange((Screen)(Object)this);
    }

    /** @reason Skips listeners that aren't navigable when using Tab and the arrow keys, see {@link NavigableWidget}. */
    @ModifyReturnValue(method = "children", at = @At("RETURN"))
    private List<? extends GuiEventListener> modify_children_Persephone(List<? extends GuiEventListener> children) {
        if (!this.navigating_Persephone) return children;
        List<GuiEventListener> navigable = new ArrayList<>(children);
        navigable.removeIf(listener -> (listener instanceof NavigableWidget widget) && (!widget.isFocusable() || !widget.isNavigable()));
        return navigable;
    }

}
