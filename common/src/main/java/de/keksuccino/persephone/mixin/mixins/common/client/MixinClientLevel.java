package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.event.client.BlockActions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public class MixinClientLevel {

    // All blocks that the server changes go through this method, also while the client still waits for an answer to what the player did
    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
    private void before_setServerVerifiedBlockState_Persephone(BlockPos pos, BlockState blockState, int updateFlag, CallbackInfo info) {
        BlockActions.onServerBlock((ClientLevel)(Object)this, pos, blockState);
    }

    // Vanilla only calls this for blocks that the player changed, when the server is done with them
    @Inject(method = "syncBlockState", at = @At("HEAD"))
    private void before_syncBlockState_Persephone(BlockPos pos, BlockState state, Vec3 playerPos, CallbackInfo info) {
        BlockActions.onPredictionEnded((ClientLevel)(Object)this, pos);
    }

}
