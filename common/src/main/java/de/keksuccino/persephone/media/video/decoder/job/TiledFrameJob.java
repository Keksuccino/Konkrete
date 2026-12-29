package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnknownNullability;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * The steps that all codecs have in common. They overlap each other and run on several threads:
 * <ol>
 *     <li>Preparing: sets up everything that depends on the frames before. Only this step waits until they are parsed.</li>
 *     <li>Parsing: one thread per tile reads the symbols and writes {@link RowCommands}. Codecs without tiles have a single one.</li>
 *     <li>Reconstruction: turns the commands into pixels, one superblock row per thread. A row stays a bit behind the row above it, see {@link RowProgress}.</li>
 *     <li>Loop filters, which are different for every codec. They can be a part of the reconstruction, or have their own tasks.</li>
 * </ol>
 * The task of a row can filter the superblock at the left of the current one right after reconstructing the current one. With a lag of at least 2, the row above has filtered everything by then that
 * this needs, and nobody reads the unfiltered pixels anymore if the row below gets the last line of this row from a copy. That needs no synchronization at all, and the pixels are still in
 * the caches of the CPU.<br><br>
 *
 * A "superblock" is the largest block of the codec. Codecs with tiny blocks can use a group of neighbor blocks instead, it's just the unit that threads work with.
 *
 * @param <T> The scratch objects of a thread.
 */
public abstract class TiledFrameJob<T> extends FrameJob implements RowProgress.Requirements {

    // Kinds of tasks
    private static final int PREPARE = 0;
    private static final int PARSE_TILE = 1;
    private static final int RECONSTRUCT_ROW = 2;
    /** The tasks of the codec start with this number. */
    protected static final int FIRST_FILTER_TASK = 3;

    @NotNull
    private final RowCommandPool commandPool;
    private VideoFrame picture;
    private VideoFrame[] references;

    // Tiles
    private byte[][] tileData = new byte[1][];
    private int[] tileOffsets = new int[1];
    private int[] tileSizes = new int[1];
    private int tileColumns;
    private int tiles;
    /** The first superblock column of every tile column and the first superblock row of every tile row. Both have one more entry with the end. */
    private int[] tileColumnStarts;
    private int[] tileRowStarts;
    private int nextTile;
    private int parsedTiles;
    private boolean preparing;
    private boolean prepared;
    /** Tiles that some thread still has to parse. Unlike {@link #parsedTiles}, it changes without the lock. */
    private final AtomicInteger openTiles = new AtomicInteger();
    /** Number of parsed superblock rows per tile. */
    private AtomicIntegerArray parsedRows = new AtomicIntegerArray(1);
    /** The command buffers of all superblock rows, at {@code row * tile columns + tile column}. The parser sets them before it publishes the row. */
    private RowCommands[] commands = new RowCommands[1];

    /** The progress of the reconstruction. */
    protected final RowProgress reconstruction = new RowProgress();

    protected TiledFrameJob(@NotNull ThreadedDecoder<?> decoder, @NotNull RowCommandPool commandPool) {
        super(decoder);
        this.commandPool = commandPool;
    }

    /**
     * Sets the job up for a new frame. {@link #setTile} has to follow for every tile, unless the codec finds the data of its tiles on its own in {@link #startTile}.
     *
     * @param picture See {@link FrameJob#begin(VideoFrame, VideoFrame[])}.
     * @param references Up to {@link RowCommands#REFERENCES} frames.
     * @param tileColumnStarts The first superblock column of every tile column, and the end of the last one. The job only reads the array.
     * @param tileRowStarts The same for the rows.
     * @param lag How many superblocks the reconstruction of a row has to stay behind the row above, see {@link RowProgress#start}.
     */
    protected final void begin(@NotNull VideoFrame picture, @Nullable VideoFrame @NotNull [] references, int @NotNull [] tileColumnStarts, int tileColumns, int @NotNull [] tileRowStarts, int tileRows, int lag) {
        this.begin(picture, references);
        this.picture = picture;
        this.references = references;
        this.tileColumns = tileColumns;
        this.tileColumnStarts = tileColumnStarts;
        this.tileRowStarts = tileRowStarts;
        this.tiles = tileColumns * tileRows;
        if (this.tileData.length < this.tiles) {
            this.tileData = new byte[this.tiles][];
            this.tileOffsets = new int[this.tiles];
            this.tileSizes = new int[this.tiles];
            this.parsedRows = new AtomicIntegerArray(this.tiles);
        }
        for (int i = 0; i < this.tiles; i++) {
            this.parsedRows.set(i, 0);
        }
        this.nextTile = 0;
        this.parsedTiles = 0;
        this.openTiles.set(this.tiles);
        this.preparing = false;
        this.prepared = false;
        int rows = tileRowStarts[tileRows];
        this.reconstruction.start(rows, tileColumnStarts[tileColumns], lag);
        if (this.commands.length < (rows * tileColumns)) this.commands = new RowCommands[rows * tileColumns];
    }

    /**
     * @param tile {@code tile row * tile columns + tile column}
     */
    protected final void setTile(int tile, byte @NotNull [] data, int offset, int size) {
        this.tileData[tile] = data;
        this.tileOffsets[tile] = offset;
        this.tileSizes[tile] = size;
    }

    // For the codec. Everything with tools runs without the lock.

    /**
     * Returns the scratch objects of a thread, see {@link DecoderWorker#getTools}.
     */
    @NotNull
    protected abstract T getTools(@NotNull DecoderWorker worker);

    /**
     * Makes the scratch objects forget the frame after every task, so a thread without work doesn't keep its memory alive.
     */
    protected void clearTools(@NotNull T tools) {
    }

    /**
     * If everything that preparing and parsing need from other frames is there. Gets called with the lock.
     */
    protected abstract boolean canPrepare();

    /**
     * Sets up everything that wasn't possible before {@link #canPrepare()}.
     */
    protected abstract void prepare(@NotNull T tools);

    /**
     * Gets called before the first row of a tile.
     *
     * @param data What {@link #setTile} got for the tile. Without that call, it's NULL and the other values mean nothing.
     */
    protected abstract void startTile(@NotNull T tools, int tileRow, int tileColumn, byte @UnknownNullability [] data, int offset, int size);

    /**
     * Parses the next superblock row of the tile.
     *
     * @param commands Not cleared yet, see {@link RowCommands#start}.
     */
    protected abstract void parseRow(@NotNull T tools, @NotNull RowCommands commands);

    /**
     * Gets called after the last row of a tile.
     */
    protected void endTile(@NotNull T tools, int tileRow, int tileColumn) {
    }

    /**
     * Gets called once after {@link #endTile} of all tiles, by the thread that was the last one. {@link VideoFrame#parsed} gets set afterwards.
     */
    protected void endParsing(@NotNull T tools) {
    }

    /**
     * Gets called when a thread starts with a superblock row or goes on with it.
     */
    protected abstract void startRow(@NotNull T tools, int row, int tileRow);

    /**
     * Turns the commands of a superblock into pixels.
     *
     * @param row Superblock row in the frame.
     * @param column Superblock column in the frame.
     * @param index Number of the superblock in the commands.
     */
    protected abstract void reconstruct(@NotNull T tools, int row, int column, int tileColumn, @NotNull RowCommands commands, int index);

    /**
     * Gets called after the last superblock of a row.
     */
    protected void endRow(@NotNull T tools, int row) {
    }

    /**
     * Gets called when a superblock row is reconstructed and {@link #reconstruction} knows it, with the lock.
     */
    protected void finishRow(int row) {
    }

    /**
     * Gives the worker the next step of the loop filters if there is one that can start now, or anything else that is more important than reconstructing more superblocks. Gets called with
     * the lock.
     */
    protected boolean pickFilter(@NotNull DecoderWorker worker) {
        return false;
    }

    /**
     * Does the work of a task of {@link #pickFilter}.
     *
     * @return False if the task can't go on right now, so it has to get paused.
     */
    protected boolean runFilter(@NotNull T tools, int task, int index) {
        throw new IllegalStateException("There are no filter tasks");
    }

    /**
     * Gets called when a task of {@link #pickFilter} is done, with the lock.
     */
    protected void finishFilter(int task, int index) {
    }

    /**
     * Gets called when a task of {@link #pickFilter} has to get paused, with the lock.
     */
    protected void pauseFilter(int task, int index) {
        throw new IllegalStateException("The task can't get paused");
    }

    /**
     * If the pixels of the whole frame are finished. Gets called with the lock.
     */
    protected boolean isFiltered() {
        return this.reconstruction.getFirstOpenRow() == this.reconstruction.getRows();
    }

    // Tasks

    @Override
    protected final boolean isParsing() {
        return (this.preparing && !this.prepared) || (this.nextTile > this.parsedTiles);
    }

    @Override
    protected final boolean pickParsing(@NotNull DecoderWorker worker) {
        if (this.hasFailed()) return false;
        if (!this.prepared) {
            if (this.preparing || !this.canPrepare()) return false;
            if (this.hasFailedReference()) {
                this.cancel();
                return false;
            }
            this.preparing = true;
            return this.assign(worker, PREPARE, 0);
        }
        if (this.nextTile >= this.tiles) return false;
        return this.assign(worker, PARSE_TILE, this.nextTile++);
    }

    @Override
    protected final boolean pickPixels(@NotNull DecoderWorker worker) {
        if (this.hasFailed() || !this.prepared) return false;
        if (this.pickFilter(worker)) return true;
        int row = this.reconstruction.pick(this);
        return (row >= 0) && this.assign(worker, RECONSTRUCT_ROW, row);
    }

    /**
     * If all tiles parsed a superblock row.
     */
    @Override
    public final boolean isRowReady(int row) {
        int tileRow = findTile(this.tileRowStarts, row);
        int needed = row - this.tileRowStarts[tileRow] + 1;
        for (int tileColumn = 0; tileColumn < this.tileColumns; tileColumn++) {
            if (this.parsedRows.get((tileRow * this.tileColumns) + tileColumn) < needed) return false;
        }
        return true;
    }

    /**
     * If the reference frames are far enough for a superblock.
     */
    @Override
    public final boolean canContinue(int row, int column) {
        int tileColumn = findTile(this.tileColumnStarts, column);
        int[] requiredRows = this.commands[(row * this.tileColumns) + tileColumn].requiredRows;
        int index = (column - this.tileColumnStarts[tileColumn]) * RowCommands.REFERENCES;
        for (int i = 0; i < this.references.length; i++) {
            VideoFrame reference = this.references[i];
            if ((reference != null) && (requiredRows[index + i] > reference.finishedRows)) return false;
        }
        return true;
    }

    private static int findTile(int[] starts, int position) {
        int tile = 0;
        // Tiles can be empty
        while (starts[tile + 1] <= position) tile++;
        return tile;
    }

    @Override
    protected final boolean runTask(@NotNull DecoderWorker worker, int task, int index) {
        T tools = this.getTools(worker);
        try {
            switch (task) {
                case PREPARE -> this.prepare(tools);
                case PARSE_TILE -> this.parseTile(tools, index);
                case RECONSTRUCT_ROW -> {
                    return this.reconstructRow(tools, index);
                }
                default -> {
                    return this.runFilter(tools, task, index);
                }
            }
            return true;
        } finally {
            this.clearTools(tools);
        }
    }

    private void parseTile(T tools, int tile) {
        int tileRow = tile / this.tileColumns;
        int tileColumn = tile % this.tileColumns;
        this.startTile(tools, tileRow, tileColumn, this.tileData[tile], this.tileOffsets[tile], this.tileSizes[tile]);
        int firstRow = this.tileRowStarts[tileRow];
        for (int row = firstRow, end = this.tileRowStarts[tileRow + 1]; row < end; row++) {
            if (this.picture.failed) return;
            RowCommands commands = this.commandPool.take();
            this.commands[(row * this.tileColumns) + tileColumn] = commands;
            this.parseRow(tools, commands);
            this.parsedRows.set(tile, row - firstRow + 1);
            this.threads.signalWork();
        }
        this.endTile(tools, tileRow, tileColumn);
        if (this.openTiles.decrementAndGet() == 0) this.endParsing(tools);
    }

    /**
     * Reconstructs superblocks until the row is complete or can't go on.
     *
     * @return True if the row is complete.
     */
    private boolean reconstructRow(T tools, int row) {
        RowProgress progress = this.reconstruction;
        this.startRow(tools, row, findTile(this.tileRowStarts, row));
        int column = progress.getColumnsDone(row);
        int columns = progress.getColumns();
        while (column < columns) {
            if (!progress.await(row, column, this)) return false;
            int tileColumn = findTile(this.tileColumnStarts, column);
            this.reconstruct(tools, row, column, tileColumn, this.commands[(row * this.tileColumns) + tileColumn], column - this.tileColumnStarts[tileColumn]);
            if (progress.advance(row, ++column)) this.threads.signalWork();
        }
        this.endRow(tools, row);
        return true;
    }

    @Override
    protected final void pauseTask(int task, int index) {
        if (task == RECONSTRUCT_ROW) {
            this.reconstruction.pause(index);
        } else {
            this.pauseFilter(task, index);
        }
    }

    @Override
    protected final void finishTask(int task, int index) {
        switch (task) {
            case PREPARE -> this.prepared = true;
            case PARSE_TILE -> {
                if (++this.parsedTiles == this.tiles) this.picture.parsed = true;
            }
            case RECONSTRUCT_ROW -> {
                this.reconstruction.finish(index);
                for (int i = index * this.tileColumns, end = i + this.tileColumns; i < end; i++) {
                    this.recycle(i);
                }
                this.finishRow(index);
            }
            default -> this.finishFilter(task, index);
        }
    }

    @Override
    protected final boolean isDone() {
        return (this.parsedTiles == this.tiles) && this.isFiltered();
    }

    /**
     * Publishes the finished pixels for {@link #finishRow}, if the loop filters are a part of the reconstruction.
     *
     * @param rowHeight The height of a superblock row in luma rows.
     * @param unfinishedRows How many luma rows at the end of a superblock row can still change when the row below gets filtered.
     */
    protected final void publishRows(int rowHeight, int unfinishedRows) {
        int rows = this.reconstruction.getFirstOpenRow();
        if (rows == this.reconstruction.getRows()) {
            this.setFinishedRows(VideoFrame.ALL_ROWS);
        } else if (rows > 0) {
            this.setFinishedRows((rows * rowHeight) - unfinishedRows);
        }
    }

    /**
     * Publishes that everything above a luma row is finished, and wakes up threads that wait for the picture if that was the last one. Needs the lock.
     */
    protected final void setFinishedRows(int rows) {
        if (this.hasFailedReference()) {
            this.fail();
            return;
        }
        this.picture.finishedRows = rows;
        if (rows == VideoFrame.ALL_ROWS) this.threads.completed.signalAll();
    }

    @Override
    protected void releaseAll() {
        for (int i = 0; i < this.commands.length; i++) {
            this.recycle(i);
        }
        Arrays.fill(this.tileData, null);
        this.picture = null;
    }

    private void recycle(int index) {
        RowCommands commands = this.commands[index];
        this.commands[index] = null;
        if (commands != null) this.commandPool.recycle(commands);
    }

}
