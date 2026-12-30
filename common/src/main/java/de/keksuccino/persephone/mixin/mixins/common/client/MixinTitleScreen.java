package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.debug.DebugMenu;
import de.keksuccino.persephone.debug.TitleScreenButtonPlacement;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public abstract class MixinTitleScreen extends Screen {

    /** NULL outside of development environments. */
    @Unique @Nullable private AbstractWidget debugButton_Persephone;

    // Dummy constructor
    private MixinTitleScreen(Component title) {
        super(title);
    }

    /** @reason Adds the button of the {@link DebugMenu}, but only in development environments. */
    @Inject(method = "init", at = @At("RETURN"))
    private void after_init_Persephone(CallbackInfo info) {
        if (!DebugMenu.isAvailable()) return;
        this.debugButton_Persephone = this.addRenderableWidget(DebugMenu.createButton(this));
        TitleScreenButtonPlacement.update(this, this.debugButton_Persephone);
    }

    // Other mods can move their buttons at any time, also after init
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void before_extractRenderState_Persephone(GuiGraphicsExtractor graphics, CallbackInfo info) {
        if (this.debugButton_Persephone != null) TitleScreenButtonPlacement.update(this, this.debugButton_Persephone);
    }

}
