package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import java.util.Optional;
import java.util.function.Function;

/**
 * Events about what the player does with blocks. What other players do never counts.
 */
public final class BlockEvents {

    private static final Parameter BROKE_WITH_ITEM_KEY = Parameter.builder("broke_with_item_key", ParameterType.TEXT).example("minecraft:diamond_pickaxe").optional().build();

    /**
     * The player broke a block. Happens when the server confirms it, which is a moment after the block disappeared on the screen. So it never happens for blocks that the server puts back, for example in protected areas.
     *
     * <p>For blocks with more than one part, like doors, this only happens once, for the part that the player hit. Breaking one of several turtle eggs counts too.</p>
     */
    public static final EventType<BlockBreak> BROKEN = blockBuilder("block_broken", BlockBreak::state, BlockBreak::pos)
            .variable(BROKE_WITH_ITEM_KEY, broken -> broken.item().isEmpty() ? "" : SharedVariables.writeKey(broken.item().getItem()))
            .legacyIdentifiers("block_broke")
            .build();

    /**
     * The player placed a block. Happens when the server confirms it, which is a moment after the block showed up on the screen. So it never happens for blocks that the server removes again, for example in protected areas.
     *
     * <p>Counts for all items that are a block, also if that gets added to an existing one, like the second half of a slab. Water and lava from a bucket and things like paintings don't count. For blocks with more than one part, like doors,
     * this only happens once, for the part where the player placed it.</p>
     */
    public static final EventType<BlockPlacement> PLACED = blockBuilder("block_placed", BlockPlacement::state, BlockPlacement::pos).build();

    /**
     * The player successfully right-clicked a block. Either the block did something, like a chest that opens, or the item in the hand did something with it, like a hoe with dirt. Placing another block next to it is {@link #PLACED} instead.
     *
     * <p>This doesn't wait for the server, so a server that protects an area can still undo what the player did.</p>
     */
    public static final EventType<BlockInteraction> INTERACTED = blockBuilder("block_interacted", BlockInteraction::state, BlockInteraction::pos).legacyIdentifiers("interacted_with_block").build();

    /**
     * The player stepped onto another block, or landed on one after a jump or a fall, also if it's the same one as before. Also happens for the first block after joining a world. Flying over blocks, riding something and standing on an
     * entity don't count.
     */
    public static final EventType<BlockStep> STEPPED_ON = blockBuilder("block_stepped_on", BlockStep::state, BlockStep::pos)
            .source(PlayerState.changed(BlockEvents::getBlockBelow, (player, previous, current) -> current.map(pos -> new BlockStep(pos, player.level().getBlockState(pos))).orElse(null)))
            .legacyIdentifiers("stepping_on_block")
            .build();

    private BlockEvents() {
    }

    static void registerAll() {
        ClientEvents.register(BROKEN, PLACED, INTERACTED, STEPPED_ON);
    }

    /**
     * Starts an event about a block, which already has the variables for that.
     */
    @NotNull
    static <T> EventType.Builder<T> blockBuilder(@NotNull String id, @NotNull Function<T, BlockState> state, @NotNull Function<T, BlockPos> pos) {
        return ClientEvents.<T>builder(id, Category.WORLD, Availability.WORLD)
                .variable(SharedVariables.BLOCK_KEY, data -> SharedVariables.writeKey(state.apply(data).getBlock()))
                .variable(SharedVariables.BLOCK_POS_X, data -> ParameterSyntax.write(pos.apply(data).getX()))
                .variable(SharedVariables.BLOCK_POS_Y, data -> ParameterSyntax.write(pos.apply(data).getY()))
                .variable(SharedVariables.BLOCK_POS_Z, data -> ParameterSyntax.write(pos.apply(data).getZ()));
    }

    /**
     * @return The block that carries the player. Empty if there is none, for example while they are in the air.
     */
    @NotNull
    private static Optional<BlockPos> getBlockBelow(@NotNull LocalPlayer player) {
        // Players can also touch the ground with their feet while they sit in something
        return player.isPassenger() ? Optional.empty() : player.mainSupportingBlockPos;
    }

    /**
     * @param state The broken block, how it was before.
     * @param item A copy of what the player had in their main hand, or an empty stack if that was nothing.
     */
    public record BlockBreak(@NotNull BlockPos pos, @NotNull BlockState state, @NotNull ItemStack item) {
    }

    /**
     * @param previousState What was there before, mostly air, but it can also be water or something like grass. For slabs, candles and everything else that can be more than once in the same place, it can also be the same block.
     */
    public record BlockPlacement(@NotNull BlockPos pos, @NotNull BlockState state, @NotNull BlockState previousState) {
    }

    /**
     * @param state The block how it was before the click.
     * @param hand The one that got used, which is the off hand if the main hand can't do anything with the block.
     */
    public record BlockInteraction(@NotNull BlockPos pos, @NotNull BlockState state, @NotNull InteractionHand hand) {
    }

    public record BlockStep(@NotNull BlockPos pos, @NotNull BlockState state) {
    }

}
