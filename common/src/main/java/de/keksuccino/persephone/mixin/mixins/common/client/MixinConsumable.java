package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.event.client.ItemActions;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Consumable.class)
public class MixinConsumable {

    // HEAD, because the last item of a stack is gone at the end. The integrated server runs this too, but its players are no local ones. For the local one, the game waits until the server says that the item is consumed, except for items that
    // take no time at all.
    @Inject(method = "onConsume", at = @At("HEAD"))
    private void before_onConsume_Persephone(Level level, LivingEntity user, ItemStack stack, CallbackInfoReturnable<ItemStack> info) {
        if (user instanceof LocalPlayer) ItemActions.onConsumed(stack);
    }

}
