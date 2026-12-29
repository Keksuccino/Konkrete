package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Gui.class)
public interface AccessorMixinGui {

    /**
     * @reason Only for {@link de.keksuccino.persephone.rendering.GuiUtils#setScreenDirect(Screen)}, use that one. The normal {@link Gui#setScreen(Screen)} would also close the old screen and
     * initialize the new one.
     */
    @Accessor("screen") void set_screen_Persephone(Screen screen);

}
