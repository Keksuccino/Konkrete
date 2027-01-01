package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.player.PlayerUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Gets called by the mixins when the own player does something with a block, and fires the events of {@link BlockEvents} for it.
 */
@ApiStatus.Internal
public final class BlockActions {

    private static final PredictedBlockChanges PREDICTIONS = new PredictedBlockChanges();

    /** Counts up with every block that the player places, so {@link #useBlock} knows if a click placed one. */
    private static int placedBlocks = 0;

    private BlockActions() {
    }

    /**
     * @param vanilla Breaks the block in the world of the client, and returns TRUE if that worked.
     */
    public static boolean breakBlock(@NotNull BlockPos pos, @NotNull BooleanSupplier vanilla) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!BlockEvents.BROKEN.hasListeners() || (player == null)) return vanilla.getAsBoolean();
        Level level = player.level();
        BlockState state = level.getBlockState(pos);
        ItemStack item = player.getMainHandItem().copy();
        if (!vanilla.getAsBoolean()) return false;
        BlockEvents.BlockBreak data = new BlockEvents.BlockBreak(pos.immutable(), state, item);
        PREDICTIONS.addBroken(level, pos, state, current -> EndOfTick.fire(BlockEvents.BROKEN, data));
        return true;
    }

    /**
     * Also gets called in the thread of the integrated server, and if something other than a player places a block.
     *
     * @param vanilla Places the block in the world, and returns TRUE if that worked.
     */
    public static boolean placeBlock(@NotNull BlockPlaceContext context, @NotNull BlockState placed, @NotNull BooleanSupplier vanilla) {
        if (!(context.getPlayer() instanceof LocalPlayer)) return vanilla.getAsBoolean();
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos().immutable();
        BlockState previous = level.getBlockState(pos);
        if (!vanilla.getAsBoolean()) return false;
        placedBlocks++;
        if (!BlockEvents.PLACED.hasListeners()) return true;
        PREDICTIONS.addPlaced(level, pos, previous, placed.getBlock(), current -> {
            // The server knows better how the block looks, for example which fences are connected. But if it's another one by now, this still is about the one that the player placed.
            BlockState state = current.is(placed.getBlock()) ? current : placed;
            EndOfTick.fire(BlockEvents.PLACED, new BlockEvents.BlockPlacement(pos, state, previous));
        });
        return true;
    }

    /**
     * @param vanilla Uses the block, or the item in the hand on it.
     */
    @NotNull
    public static InteractionResult useBlock(@NotNull LocalPlayer player, @NotNull InteractionHand hand, @NotNull BlockHitResult hit, @NotNull Supplier<InteractionResult> vanilla) {
        if (!BlockEvents.INTERACTED.hasListeners()) return vanilla.get();
        Level level = player.level();
        BlockPos pos = hit.getBlockPos().immutable();
        BlockState state = level.getBlockState(pos);
        // For spectators, the game returns the same result for all blocks, but the server only reacts to some of them, like chests
        boolean usable = (PlayerUtils.getGameMode(player) != GameType.SPECTATOR) || state.showAsInteractableInSpectatorMode(level, pos, hit);
        int placedBefore = placedBlocks;
        InteractionResult result = vanilla.get();
        if (usable && result.consumesAction() && (placedBefore == placedBlocks) && !ItemActions.isEatingInsteadOfPlacing(player)) EndOfTick.fire(BlockEvents.INTERACTED, new BlockEvents.BlockInteraction(pos, state, hand));
        return result;
    }

    /**
     * For every block that the server sends.
     */
    public static void onServerBlock(@NotNull ClientLevel level, @NotNull BlockPos pos, @NotNull BlockState state) {
        PREDICTIONS.onServerBlock(level, pos, state);
    }

    /**
     * When the server is done with everything that the player did to this block, no matter if it accepted that.
     */
    public static void onPredictionEnded(@NotNull ClientLevel level, @NotNull BlockPos pos) {
        PREDICTIONS.onPredictionEnded(level, pos);
    }

}
