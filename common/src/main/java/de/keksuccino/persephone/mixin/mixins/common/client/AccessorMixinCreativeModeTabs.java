package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CreativeModeTabs.class)
public interface AccessorMixinCreativeModeTabs {

    @Accessor("CACHED_PARAMETERS") static void set_CACHED_PARAMETERS_Persephone(@Nullable CreativeModeTab.ItemDisplayParameters parameters) {
        throw new AssertionError();
    }

}
