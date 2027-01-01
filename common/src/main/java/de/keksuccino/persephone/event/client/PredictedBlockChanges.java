package de.keksuccino.persephone.event.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

/**
 * Finds out which blocks the player really broke and placed. The client already changes them while it still waits for the server, which can reject that, for example in protected areas. So this remembers what the client did until the server
 * sends a block that fits.
 *
 * <p>How that works in Minecraft: the server first sends how the blocks look now, and then that it's done with everything up to a certain action. At that point, the client puts all blocks back that the server didn't change. Some
 * changes still come after that, for example if the server needs longer for breaking a block than the client, or if it's an old version behind a proxy. That's why everything stays in here for some more time.</p>
 *
 * <p>Only works in the main thread. Every method needs the level of the client, because nothing from an old one counts anymore.</p>
 */
final class PredictedBlockChanges {

    /** How long a change can still come after the server was done with the action. The slow blocks, like obsidian, need the most. */
    static final int LATE_TICKS = 100;
    /** Only for servers that never answer. */
    static final int MAX_TICKS = 1200;

    /** In the order the player did it. Mostly empty. */
    private final List<Prediction> predictions = new ArrayList<>();
    /** Weak, so nothing keeps the old world in memory after leaving it. */
    private WeakReference<Level> level = new WeakReference<>(null);

    /**
     * @param previous The block that got broken.
     * @param onConfirmed Gets the block that is there now, mostly air or water.
     */
    void addBroken(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState previous, @NotNull Consumer<BlockState> onConfirmed) {
        this.add(level, new Prediction(pos.immutable(), previous, null, onConfirmed));
    }

    /**
     * @param previous What was there before, mostly air, but also something like grass.
     * @param onConfirmed Gets the block that is there now. Mostly the placed one, but some turn into another one right away, like a sponge in water.
     */
    void addPlaced(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState previous, @NotNull Block placed, @NotNull Consumer<BlockState> onConfirmed) {
        this.add(level, new Prediction(pos.immutable(), previous, placed, onConfirmed));
    }

    private void add(@NotNull Level level, @NotNull Prediction prediction) {
        if (this.level.get() != level) {
            this.predictions.clear();
            this.level = new WeakReference<>(level);
        }
        long time = level.getGameTime();
        // If the player can change this block again after the server was done with it, the server didn't accept the old change
        this.predictions.removeIf(other -> other.isOver(time) || (other.ended && other.pos.equals(prediction.pos)));
        prediction.lastTime = time + MAX_TICKS;
        this.predictions.add(prediction);
    }

    /**
     * Has to get called for every block that the server sends. Nearly always does nothing, because there are no predictions.
     */
    void onServerBlock(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state) {
        if (this.predictions.isEmpty() || (this.level.get() != level)) return;
        List<Prediction> confirmed = null;
        long time = level.getGameTime();
        Iterator<Prediction> iterator = this.predictions.iterator();
        while (iterator.hasNext()) {
            Prediction prediction = iterator.next();
            if (!prediction.pos.equals(pos)) continue;
            if (prediction.isOver(time)) {
                iterator.remove();
                continue;
            }
            // Everything after that needs this one. A block that never got placed can't get broken.
            if (!prediction.isConfirmedBy(state)) break;
            iterator.remove();
            if (confirmed == null) confirmed = new ArrayList<>(2);
            confirmed.add(prediction);
        }
        if (confirmed == null) return;
        for (Prediction prediction : confirmed) prediction.onConfirmed.accept(state);
    }

    /**
     * Has to get called when the server is done with everything that the player did to this block.
     */
    void onPredictionEnded(@NotNull Level level, @NotNull BlockPos pos) {
        if (this.predictions.isEmpty() || (this.level.get() != level)) return;
        long lastTime = level.getGameTime() + LATE_TICKS;
        for (Prediction prediction : this.predictions) {
            if (prediction.ended || !prediction.pos.equals(pos)) continue;
            prediction.ended = true;
            prediction.lastTime = lastTime;
        }
    }

    private static final class Prediction {

        private final BlockPos pos;
        private final BlockState previous;
        /** NULL if the block got broken. */
        @Nullable
        private final Block placed;
        private final Consumer<BlockState> onConfirmed;
        /** If the server is done with it, and the client already put the old block back. */
        private boolean ended = false;
        /** In game time, which stands still while the game is paused. */
        private long lastTime;

        private Prediction(@NotNull BlockPos pos, @NotNull BlockState previous, @Nullable Block placed, @NotNull Consumer<BlockState> onConfirmed) {
            this.pos = pos;
            this.previous = previous;
            this.placed = placed;
            this.onConfirmed = onConfirmed;
        }

        private boolean isOver(long time) {
            return time > this.lastTime;
        }

        private boolean isConfirmedBy(@NotNull BlockState state) {
            // The server also sends the old block if it rejects the change
            if (state == this.previous) return false;
            boolean isPreviousBlock = state.is(this.previous.getBlock());
            if (this.placed != null) return state.is(this.placed) || (!this.ended && !isPreviousBlock);
            // Breaking one of several turtle eggs leaves the same block with less eggs. But after the client put the block back, the player can also change it in other ways, like opening a door.
            return !this.ended || !isPreviousBlock;
        }

    }

}
