package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * Keeps track of a step of decoding that goes through every row of blocks from the left to the right, on several threads at once. Every row has to stay some blocks behind the row above it, because it
 * needs its pixels. A block can have other requirements too, see {@link Requirements}.<br><br>
 *
 * Every row goes through this:
 * <ol>
 *     <li>{@link #pick} chooses a row that can start or go on, with the {@link DecoderThreads#lock lock} of the threads.</li>
 *     <li>A task works on the row without the lock. It starts at {@link #getColumnsDone}, calls {@link #await} before every column and {@link #advance} after it.</li>
 *     <li>When the task is over, {@link #finish} or {@link #pause} gets called, with the lock again.</li>
 * </ol>
 * The number of finished columns is atomic, so rows can follow each other closely without the lock. The states of the rows aren't: {@link #pick}, {@link #pause}, {@link #finish}, {@link #isRowDone}
 * and {@link #getFirstOpenRow()} need the lock.
 */
public final class RowProgress {

    private static final int WAITING = 0;
    private static final int RUNNING = 1;
    private static final int DONE = 2;

    /** A paused row only goes on once the row above is this many more columns ahead than necessary, so rows don't get paused over and over again. */
    private static final int RESUME_MARGIN = 2;
    /** How often a row checks if it can go on before it gets paused. That's only a few microseconds. */
    private static final int SPINS = 200;

    private int rows;
    private int columns;
    private int lag;
    private int[] states = new int[1];
    private int firstOpenRow;
    /** Number of finished columns per row. */
    private AtomicIntegerArray columnsDone = new AtomicIntegerArray(1);
    /** For paused rows, how many columns the row above needs until the row can go on, otherwise 0. */
    private AtomicIntegerArray resumeAt = new AtomicIntegerArray(1);

    /**
     * Prepares the object for a new frame, before any thread works on it.
     *
     * @param rows Number of rows of the frame.
     * @param columns Number of columns of the frame.
     * @param lag How many columns a row has to stay behind the row above, at least 1.
     */
    public void start(int rows, int columns, int lag) {
        this.rows = rows;
        this.columns = columns;
        this.lag = lag;
        this.firstOpenRow = 0;
        if (this.states.length < rows) {
            this.states = new int[rows];
            this.columnsDone = new AtomicIntegerArray(rows);
            this.resumeAt = new AtomicIntegerArray(rows);
        }
        Arrays.fill(this.states, 0, rows, WAITING);
        for (int i = 0; i < rows; i++) {
            this.columnsDone.set(i, 0);
            this.resumeAt.set(i, 0);
        }
    }

    public int getRows() {
        return this.rows;
    }

    public int getColumns() {
        return this.columns;
    }

    /**
     * How many columns of a row are finished, so that's also the column where a paused row has to go on. Works without the lock. All pixels of these columns are visible to the thread that calls this.
     */
    public int getColumnsDone(int row) {
        return this.columnsDone.get(row);
    }

    /**
     * If a row is done and its task is over, including everything that the task did after the last column. Needs the lock.<br>
     * {@link #getColumnsDone} isn't enough to find that out, because it has the last column already while the task still runs.
     */
    public boolean isRowDone(int row) {
        return this.states[row] == DONE;
    }

    /**
     * The first row that isn't done yet, or the number of rows if all of them are. All rows above are done. Needs the lock.
     */
    public int getFirstOpenRow() {
        return this.firstOpenRow;
    }

    /**
     * Picks the first row that can start or go on. Needs the lock. The caller has to run a task for the row, and call {@link #finish} or {@link #pause} when it's over. No other task gets the row
     * until then.
     *
     * @return The row, or -1 if there is none.
     */
    public int pick(@NotNull Requirements requirements) {
        for (int row = this.firstOpenRow; row < this.rows; row++) {
            if (this.states[row] != WAITING) continue;
            int column = this.columnsDone.get(row);
            if (requirements.isRowReady(row) && this.canContinue(row, column, RESUME_MARGIN, requirements)) {
                this.states[row] = RUNNING;
                this.resumeAt.set(row, 0);
                return row;
            }
            // The rows below can't be further than this one
            if (column == 0) return -1;
        }
        return -1;
    }

    private boolean canContinue(int row, int column, int margin, Requirements requirements) {
        if ((row > 0) && (this.columnsDone.get(row - 1) < Math.min(this.columns, column + this.lag + margin))) return false;
        return requirements.canContinue(row, column);
    }

    /**
     * Checks if the task of a row can go on with a column, and waits a tiny moment for that if necessary. Only for the task that works on the row, without the lock.
     *
     * @return False if the row has to get paused. The task has to end then, and {@link #pause} has to get called.
     */
    public boolean await(int row, int column, @NotNull Requirements requirements) {
        if (this.canContinue(row, column, 0, requirements)) return true;
        for (int i = 0; i < SPINS; i++) {
            Thread.onSpinWait();
            if (this.canContinue(row, column, 0, requirements)) return true;
        }
        this.resumeAt.set(row, Math.min(this.columns, column + this.lag + RESUME_MARGIN));
        return false;
    }

    /**
     * Publishes the progress of a row, and everything the thread wrote before. Only for the task that works on the row, without the lock. The columns have to be complete, because the row below reads
     * their pixels right away.
     *
     * @param columns Number of finished columns.
     * @return If the row below is paused and can go on now, so another thread should look for work, see {@link DecoderThreads#signalWork()}.
     */
    public boolean advance(int row, int columns) {
        this.columnsDone.set(row, columns);
        if ((row + 1) >= this.rows) return false;
        int resumeAt = this.resumeAt.get(row + 1);
        return (resumeAt != 0) && (columns >= resumeAt);
    }

    /**
     * Has to get called with the lock when the task of a row ended without finishing it. {@link #pick} can choose the row again afterwards.
     */
    public void pause(int row) {
        this.states[row] = WAITING;
    }

    /**
     * Has to get called with the lock when the task of a row is over and all of its columns are done. Never call it while the task still runs, because others rely on everything it does up to its end.
     */
    public void finish(int row) {
        this.states[row] = DONE;
        while ((this.firstOpenRow < this.rows) && (this.states[this.firstOpenRow] == DONE)) this.firstOpenRow++;
    }

    /**
     * What the blocks of a row need, apart from the row above.
     */
    public interface Requirements {

        /**
         * If the row can start at all. Gets called with the lock of the threads.
         */
        boolean isRowReady(int row);

        /**
         * If everything is there for a block. Only gets asked for rows that are {@link #isRowReady ready}.<br>
         * Gets called with and without the lock of the threads, and up to 200 times in a row while a thread waits for the block. So it has to be fast and must never block. It can only use values that
         * other threads publish without the lock, like volatile fields, and everything that was complete before the row became ready.
         */
        boolean canContinue(int row, int column);

    }

}
