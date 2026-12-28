package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.ToggleKeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.function.BooleanSupplier;

@Mixin(ToggleKeyMapping.class)
public interface AccessorMixinToggleKeyMapping {

    @Accessor("needsToggle") BooleanSupplier get_needsToggle_Persephone();

}
