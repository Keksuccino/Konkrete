package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import de.keksuccino.persephone.event.client.BlockActions;
import de.keksuccino.persephone.event.client.EntityEvents;
import de.keksuccino.persephone.event.client.ItemActions;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MultiPlayerGameMode.class)
public class MixinMultiPlayerGameMode {

    // The whole method, because NeoForge changes a lot inside of it. What matters is how the block looked before, and if it's gone in the end.
    @WrapMethod(method = "destroyBlock")
    private boolean wrap_destroyBlock_Persephone(BlockPos pos, Operation<Boolean> original) {
        return BlockActions.breakBlock(pos, () -> original.call(pos));
    }

    // Also gets the results of other mods, which can handle the click before vanilla does
    @WrapMethod(method = "useItemOn")
    private InteractionResult wrap_useItemOn_Persephone(LocalPlayer player, InteractionHand hand, BlockHitResult blockHit, Operation<InteractionResult> original) {
        return BlockActions.useBlock(player, hand, blockHit, () -> original.call(player, hand, blockHit));
    }

    // Not in useItemOn, because only this method tells if the block or the item did something
    @WrapMethod(method = "performUseItemOn")
    private InteractionResult wrap_performUseItemOn_Persephone(LocalPlayer player, InteractionHand hand, BlockHitResult blockHit, Operation<InteractionResult> original, @Share("ignoredItem") LocalBooleanRef ignoredItem) {
        return ItemActions.useItemOnBlock(player, hand, blockHit.getBlockPos(), () -> original.call(player, hand, blockHit), ignoredItem::get);
    }

    @WrapOperation(method = "performUseItemOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;useItemOn(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult wrap_useItemOn_in_performUseItemOn_Persephone(BlockState state, ItemStack item, Level level, Player player, InteractionHand hand, BlockHitResult blockHit, Operation<InteractionResult> original, @Share("ignoredItem") LocalBooleanRef ignoredItem) {
        boolean signIgnoresItem = ItemActions.isSignIgnoringItem(state, item);
        InteractionResult result = original.call(state, item, level, player, hand, blockHit);
        if (signIgnoresItem && result.consumesAction()) ignoredItem.set(true);
        return result;
    }

    // For everything that also works with empty hands, like doors and chests
    @ModifyExpressionValue(method = "performUseItemOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;useWithoutItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult after_useWithoutItem_in_performUseItemOn_Persephone(InteractionResult result, @Share("ignoredItem") LocalBooleanRef ignoredItem) {
        if (result.consumesAction()) ignoredItem.set(true);
        return result;
    }

    @WrapMethod(method = "useItem")
    private InteractionResult wrap_useItem_Persephone(Player player, InteractionHand hand, Operation<InteractionResult> original) {
        return ItemActions.useItem(player, hand, () -> original.call(player, hand));
    }

    // Only the result tells if the entity did something. It's never a success in spectator mode or while the item is on cooldown.
    @WrapMethod(method = "interact")
    private InteractionResult wrap_interact_Persephone(Player player, Entity entity, EntityHitResult hitResult, InteractionHand hand, Operation<InteractionResult> original) {
        InteractionResult result = ItemActions.useItemOnEntity(player, hand, entity, () -> original.call(player, entity, hitResult, hand));
        if (result.consumesAction()) EntityEvents.onInteracted(entity);
        return result;
    }

    // Only the key for dropping items outside of inventories ends up here. Inventories use LivingEntity#drop instead.
    @ModifyExpressionValue(method = "dropItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;removeFromSelected(Z)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack after_removeFromSelected_in_dropItem_Persephone(ItemStack droppedItem, LocalPlayer player) {
        ItemActions.onDropped(player, droppedItem);
        return droppedItem;
    }

}
