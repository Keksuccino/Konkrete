package de.keksuccino.persephone.mixin.mixins.common.server;

import de.keksuccino.persephone.level.entity.ServerEntityObserver;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public class MixinLivingEntity {

    // Where the game tells the clients about the death. It only gets there once per entity, and not if another mod saves the entity from dying.
    @Inject(method = "die", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;broadcastEntityEvent(Lnet/minecraft/world/entity/Entity;B)V"))
    private void on_die_Persephone(DamageSource source, CallbackInfo info) {
        LivingEntity self = (LivingEntity)(Object)this;
        if (self.level() instanceof ServerLevel level) ServerEntityObserver.onDied(level, self, source);
    }

}
