package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnknownNullability;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * The {@link FrameJob} that the decoders of all codecs extend. The codec only implements the single steps. This class makes tasks out of them, gives them to the threads in the right order, and lets
 * them wait for the frames that they need. The {@link de.keksuccino.persephone.media.video.decoder.job package} describes the way of a frame through all classes.<br><br>
 *
 * The steps overlap each other and run on several threads:
 * <ol>
 *     <li>Preparing: sets up everything that depends on the frames before. Only this step waits until they are parsed.</li>
 *     <li>Parsing: one thread per tile reads the symbols and writes {@link RowCommands}. Codecs without tiles have a single one.</li>
 *     <li>Reconstruction: turns the commands into pixels, one superblock row per thread. A row stays a bit behind the row above it, see {@link RowProgress}.</li>
 *     <li>Loop filters, which are different for every codec.</li>
 * </ol>
 *
 * There are two ways to run the loop filters:
 * <ul>
 *     <li><b>As a part of the reconstruction</b>, like VP8 and VP9: {@link #reconstruct} turns a superblock into pixels and then filters the one at the left of it. At the end of a row, it also
 *     filters the last one. That needs no synchronization at all, and the pixels are still in the caches of the CPU. Three things are necessary for it:
 *     <ul>
 *         <li>The lag in {@link #begin} has to be at least 2. Only then, the row above has already filtered everything that the filter needs.</li>
 *         <li>The last line of pixels of every superblock row has to get copied before a filter changes it. The intra prediction of the row below needs the unfiltered pixels, so it has to read that
 *         copy.</li>
 *         <li>{@link #finishRow} has to call {@link #publishRows}, with the number of pixel rows that the filter of the next row still changes.</li>
 *     </ul></li>
 *     <li><b>As tasks of their own</b>, like AV1: {@link #pickFilter} starts them, {@link #runFilter} does the work, and {@link #finishFilter} publishes the finished rows with
 *     {@link #setFinishedRows}. {@link #isFiltered()} has to tell when all of them are done.</li>
 * </ul>
 *
 * <b>Threads:</b> all methods that get the scratch objects of a thread ({@code tools}) run without the {@link DecoderThreads#lock lock}, and several of them at the same time. All others say if they
 * get called with it.<br><br>
 *
 * A "superblock" is the largest block of the codec. Codecs with tiny blocks can use a group of neighbor blocks instead, it's just the unit that threads work with. A superblock row is a row of them
 * through the whole frame, and a tile row is a row of tiles, which normally has several superblock rows.
 *
 * @param <T> The scratch objects of a thread.
 */
public abstract class TiledFrameJob<T> extends FrameJob implements RowProgress.Requirements {

    // Kinds of tasks
    private static final int PREPARE = 0;
    private static final int PARSE_TILE = 1;
    private static final int RECONSTRUCT_ROW = 2;
    /** The tasks that the codec starts in {@link #pickFilter} have to use this number or higher ones. All numbers below belong to this class. */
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
     * @param picture The frame that gets decoded. The job takes over one reference to it.
     * @param references Up to {@link RowCommands#REFERENCES} frames, with NULL for unused entries. {@link RowCommands#requiredRows} uses the same numbers for them. The job takes over one reference to
     *                   every frame, and empties the array at the end.
     * @param tileColumnStarts The first superblock column of every tile column, and the end of the last one. Worker threads read the array directly, so it must not change until the frame is over.
     * @param tileColumns Number of tile columns. The array can be longer than needed.
     * @param tileRowStarts The first superblock row of every tile row, and the end of the last one. Must not change either.
     * @param tileRows Number of tile rows. The array can be longer than needed.
     * @param lag How many superblocks the reconstruction of a row has to stay behind the row above, see {@link RowProgress#start}. At least 2 if {@link #reconstruct} also runs the loop filters.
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
     * Sets the data of a tile. Has to get called after {@link #begin} and before the job gets started. The data isn't copied, so it must not change until the frame is over.
     *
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
     * If everything that preparing and parsing need from other frames is there, see {@link VideoFrame#parsed}. Gets called with the lock, over and over until it's true. If something will never be
     * there because another frame failed, it can call {@link #cancel()} and return false.
     */
    protected abstract boolean canPrepare();

    /**
     * Sets up everything that wasn't possible before {@link #canPrepare()}. Runs once per frame, and no other task of the frame runs at the same time.
     */
    protected abstract void prepare(@NotNull T tools);

    /**
     * Gets called before the first superblock row of a tile. The same thread parses the whole tile, while other threads can work on other tiles of the frame.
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
     * Gets called after the last superblock row of a tile, on the thread that parsed it.
     */
    protected void endTile(@NotNull T tools, int tileRow, int tileColumn) {
    }

    /**
     * Gets called once after {@link #endTile} of all tiles, by the thread that was the last one. {@link VideoFrame#parsed} gets set afterwards.
     */
    protected void endParsing(@NotNull T tools) {
    }

    /**
     * Gets called when a thread starts with a superblock row or goes on with it. That can be another thread than the one before, so everything that {@link #reconstruct} needs has to get set in the
     * tools every time.
     *
     * @param row Superblock row in the frame.
     * @param tileRow The tile row that it belongs to.
     */
    protected abstract void startRow(@NotNull T tools, int row, int tileRow);

    /**
     * Turns the commands of a superblock into pixels. The row above is far enough, and so are the reference frames, see {@link RowCommands#requiredRows}.
     *
     * @param row Superblock row in the frame.
     * @param column Superblock column in the frame.
     * @param index Number of the superblock in the commands, see {@link RowCommands#superblockStarts}.
     */
    protected abstract void reconstruct(@NotNull T tools, int row, int column, int tileColumn, @NotNull RowCommands commands, int index);

    /**
     * Gets called after the last superblock of a row, still as a part of its task. The row below can be reconstructed at the same time already. {@link RowProgress#isRowDone} only becomes true after
     * this method.
     */
    protected void endRow(@NotNull T tools, int row) {
    }

    /**
     * Gets called with the lock when a superblock row is reconstructed and {@link #reconstruction} knows it. If the loop filters are a part of the reconstruction, this has to call
     * {@link #publishRows}. Codecs with own filter tasks don't need it, they publish their rows in {@link #finishFilter}.
     */
    protected void finishRow(int row) {
    }

    /**
     * Gives the worker the next step of the loop filters if there is one that can start now, or anything else that is more important than reconstructing more superblocks. Only for codecs with own
     * tasks for that, which also have to override {@link #runFilter}, {@link #finishFilter} and {@link #isFiltered()}.<br>
     * Gets called with the lock after the frame got prepared, very often and also when it's complete already.
     *
     * @return The result of {@link #assign} with {@link #FIRST_FILTER_TASK} or a higher number as task, or false if there is nothing to do right now.
     */
    protected boolean pickFilter(@NotNull DecoderWorker worker) {
        return false;
    }

    /**
     * Does the work of a task of {@link #pickFilter}, without the lock.
     *
     * @return False if the task can't go on right now, so it has to get paused. {@link #pauseFilter} has to be overridden then.
     */
    protected boolean runFilter(@NotNull T tools, int task, int index) {
        throw new IllegalStateException("There are no filter tasks");
    }

    /**
     * Gets called with the lock when a task of {@link #pickFilter} is done. As soon as more rows are completely filtered, this has to call {@link #setFinishedRows}.
     */
    protected void finishFilter(int task, int index) {
    }

    /**
     * Gets called with the lock when a task of {@link #pickFilter} has to get paused, because {@link #runFilter} returned false. By default, that isn't possible and throws an exception.
     */
    protected void pauseFilter(int task, int index) {
        throw new IllegalStateException("The task can't get paused");
    }

    /**
     * If the pixels of the whole frame are finished, including the loop filters. Gets called with the lock.<br>
     * By default, that's the case when all rows are reconstructed. Codecs with own tasks for the filters have to override it, otherwise the frame counts as complete before these tasks ran.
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
     * Tells the frames that use this one as a reference which rows they can read already. Only for codecs whose loop filters are a part of the reconstruction, and only in {@link #finishRow}. Without
     * it, those frames would have to wait until this one is completely done. If a reference frame failed, this frame fails too.
     *
     * @param rowHeight The height of a superblock row in luma rows.
     * @param unfinishedRows How many luma rows at the end of a superblock row can still change when the row below gets filtered. 0 if the frame doesn't get filtered.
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
     * Publishes that everything above a luma row is finished, so frames that use this one as a reference can read it. If that's the whole frame, it also wakes up the threads that wait for the
     * picture.<br>
     * Only call it in {@link #finishRow} or {@link #finishFilter}, because it uses {@link #fail()}: if one of the reference frames failed, the pixels of this frame are wrong too, so it fails and
     * nothing gets published.
     *
     * @param rows Number of finished luma rows, or {@link VideoFrame#ALL_ROWS} if the whole frame is done.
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
