package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.persephone.event.client.BlockActions;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockItem.class)
public class MixinBlockItem {

    // Not useOn, because that one doesn't know yet where blocks like scaffolding really end up. This also runs in the thread of the integrated server, which BlockActions ignores.
    @WrapOperation(method = "place", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/BlockItem;placeBlock(Lnet/minecraft/world/item/context/BlockPlaceContext;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean wrap_placeBlock_Persephone(BlockItem item, BlockPlaceContext context, BlockState state, Operation<Boolean> original) {
        return BlockActions.placeBlock(context, state, () -> original.call(item, context, state));
    }

}
