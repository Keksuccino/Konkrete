package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.event.client.EndOfTick;
import de.keksuccino.persephone.event.client.ItemActions;
import de.keksuccino.persephone.event.client.MovementEvents;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class MixinLivingEntity {

    // HEAD, because the method ends early on the client, which only calls it to show what the server will do. The game also counts only items that got thrown from the hand as dropped in its statistics.
    @Inject(method = "drop", at = @At("HEAD"))
    private void before_drop_Persephone(ItemStack itemStack, boolean thrownFromHand, Prediction prediction, CallbackInfoReturnable<ItemEntity> info) {
        if (thrownFromHand && ((Object)this instanceof LocalPlayer player)) ItemActions.onDropped(player, itemStack);
    }

    // The server tells the client when an item breaks, and the client still has it in the slot at that moment
    @Inject(method = "breakItem", at = @At("HEAD"))
    private void before_breakItem_Persephone(ItemStack itemStack, CallbackInfo info) {
        if ((Object)this instanceof LocalPlayer player) ItemActions.onBroken(player, itemStack);
    }

    // Not at the start or end, because the method does nothing for entities that are too weak to jump. The integrated server runs this too, but its players are no local ones.
    @Inject(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V"))
    private void before_setDeltaMovement_in_jumpFromGround_Persephone(CallbackInfo info) {
        if ((Object)this instanceof LocalPlayer player) EndOfTick.fire(MovementEvents.JUMPED, player);
    }

}
