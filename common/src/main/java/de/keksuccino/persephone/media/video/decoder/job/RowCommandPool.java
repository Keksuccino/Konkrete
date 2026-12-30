package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Unused {@link RowCommands}, shared by all frames of a decoder. {@link TiledFrameJob} takes them for the parser and gives them back once their row is reconstructed. Works on any thread.
 */
public final class RowCommandPool {

    /** The object that gets used next. All others follow through {@link RowCommands#nextUnused}. Unlike a collection, this never needs memory for giving something back. */
    @Nullable
    private RowCommands firstUnused;
    private final int initialCapacity;

    /**
     * @param initialCapacity How many ints fit into a new object before it has to grow. Frames can be parsed completely long before their reconstruction, so there can be one object for every
     *                        superblock row and tile column of several frames. It should fit to a normal row and not to the largest one.
     */
    public RowCommandPool(int initialCapacity) {
        this.initialCapacity = initialCapacity;
    }

    /**
     * Returns an unused object, or a new one if there is none. It still has the commands of an older row, see {@link RowCommands#start}.
     */
    @NotNull
    synchronized RowCommands take() {
        RowCommands commands = this.firstUnused;
        if (commands == null) return new RowCommands(this.initialCapacity);
        this.firstUnused = commands.nextUnused;
        commands.nextUnused = null;
        return commands;
    }

    /**
     * Gives back an object that nobody uses anymore. It can get used for another row right away.
     */
    synchronized void recycle(@NotNull RowCommands commands) {
        // The one that got used last is still in the caches of the CPU
        commands.nextUnused = this.firstUnused;
        this.firstUnused = commands;
    }

}
