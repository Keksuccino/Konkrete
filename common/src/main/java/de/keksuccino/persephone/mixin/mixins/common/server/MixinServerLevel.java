package de.keksuccino.persephone.mixin.mixins.common.server;

import de.keksuccino.persephone.level.entity.ServerEntityObserver;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
public class MixinServerLevel {

    // Not addEntity, because existing entities go through it too, when they change the dimension or join the world together with a player
    @Inject(method = "addFreshEntity", at = @At("RETURN"))
    private void after_addFreshEntity_Persephone(Entity entity, CallbackInfoReturnable<Boolean> info) {
        if (info.getReturnValueZ()) ServerEntityObserver.onSpawned((ServerLevel)(Object)this, entity);
    }

}
