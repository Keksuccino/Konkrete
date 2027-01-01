package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Entity.class)
public interface AccessorMixinEntity {

    @Accessor("fluidInteraction") EntityFluidInteraction get_fluidInteraction_Persephone();

    @Invoker("getSharedFlag")
    boolean invoke_getSharedFlag_Persephone(int flag);

}
