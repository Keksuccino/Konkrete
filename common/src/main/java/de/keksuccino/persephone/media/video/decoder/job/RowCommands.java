package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Everything a parser found in one row of superblocks of one tile, as a stream of ints that the reconstruction reads. Every codec has its own format for the ints.<br>
 * The parser fills it on one thread, and other threads only read it after the parser finished the row. They get reused for other rows afterwards, see {@link RowCommandPool}.
 */
public final class RowCommands {

    /** Number of entries per superblock in {@link #requiredRows}. */
    public static final int REFERENCES = 8;

    /** The ints of all blocks of the row, in decoding order. Always use the current array, it gets replaced when it's too small. */
    public int @NotNull [] data;
    /** How many ints of {@link #data} are used. */
    public int size;
    /**
     * The index of the first int in {@link #data} for every superblock. The commands belong to one row of superblocks in a single tile, so index 0 is the superblock at the left edge of the tile.
     * There is one more entry than superblocks, so the next entry is always the end.
     */
    public int @NotNull [] superblockStarts = new int[64];
    /**
     * For every superblock and reference frame, how many luma rows of the reference frame have to be finished before the superblock can get reconstructed (0 for none),
     * at {@code superblock * REFERENCES + reference frame}. The numbers of the reference frames are the ones of the array that the {@link FrameJob} got.
     */
    public int @NotNull [] requiredRows = new int[64 * REFERENCES];

    /** Only for {@link RowCommandPool}. */
    @Nullable
    RowCommands nextUnused;

    /**
     * @param initialCapacity The length of {@link #data} at the start.
     */
    public RowCommands(int initialCapacity) {
        this.data = new int[initialCapacity];
    }

    /**
     * Prepares the object for a new row. The parser has to call it before it writes anything, because the object still has the commands of an older row. {@link #superblockStarts} also has old values
     * afterwards, so the parser has to set all of them.
     *
     * @param superblocks Number of superblocks in the row, only the ones of this tile.
     */
    public void start(int superblocks) {
        this.size = 0;
        if (this.superblockStarts.length <= superblocks) {
            this.superblockStarts = new int[superblocks + 1];
            this.requiredRows = new int[superblocks * REFERENCES];
        }
        Arrays.fill(this.requiredRows, 0);
    }

    /**
     * Makes sure that {@code count} more ints fit into {@link #data} and returns the array. It can be another one than before. {@link #size} stays the same, so whoever writes the ints has to increase
     * it.
     */
    public int @NotNull [] ensure(int count) {
        if ((this.data.length - this.size) < count) this.data = Arrays.copyOf(this.data, Math.max(this.data.length * 2, this.size + count));
        return this.data;
    }

}
