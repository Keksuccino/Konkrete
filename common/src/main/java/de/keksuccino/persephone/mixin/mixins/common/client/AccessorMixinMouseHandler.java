package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MouseHandler.class)
public interface AccessorMixinMouseHandler {

    @Accessor("xpos") double get_xpos_Persephone();

    @Accessor("ypos") double get_ypos_Persephone();

}
