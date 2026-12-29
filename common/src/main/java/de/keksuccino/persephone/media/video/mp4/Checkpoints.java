package de.keksuccino.persephone.media.video.mp4;

import java.util.Arrays;

/**
 * Remembers some places of a list that only makes sense from its start on, because every entry adds something to the ones before it. So nobody has to go through the whole list again to get back to one of
 * its entries. No matter how long the list is, this never needs more than a few kilobytes: the more places there are, the larger is the distance between them.
 */
final class Checkpoints {

    private static final int CAPACITY = 512;
    private static final int INITIAL_CAPACITY = 16;

    private int distance;
    private int size;
    private long[] starts = new long[INITIAL_CAPACITY];
    private long[] values = new long[INITIAL_CAPACITY];

    /**
     * @param distance How many entries of the list there are between two checkpoints at first.
     */
    Checkpoints(int distance) {
        this.distance = distance;
    }

    /**
     * Has to be called for every entry of the list, or at least for all multiples of the initial distance, in ascending order. Entries that are known already get ignored.
     *
     * @param start What all entries before this one add up to, for example the number of samples.
     * @param value Another sum of the same kind.
     */
    void add(int entry, long start, long value) {
        if (entry != this.size * this.distance) return;
        if (this.size == CAPACITY) {
            // Only every second one stays
            this.size = CAPACITY / 2;
            this.distance *= 2;
            for (int i = 1; i < this.size; i++) {
                this.starts[i] = this.starts[i * 2];
                this.values[i] = this.values[i * 2];
            }
        }
        if (this.size == this.starts.length) {
            this.starts = Arrays.copyOf(this.starts, this.size * 2);
            this.values = Arrays.copyOf(this.values, this.size * 2);
        }
        this.starts[this.size] = start;
        this.values[this.size++] = value;
    }

    void clear() {
        this.size = 0;
    }

    /**
     * Returns the last checkpoint whose start isn't larger, or -1 if there is none.
     */
    int findByStart(long start) {
        return findLast(this.starts, this.size, start);
    }

    /**
     * Returns the last checkpoint whose value isn't larger, or -1 if there is none.
     */
    int findByValue(long value) {
        return findLast(this.values, this.size, value);
    }

    /**
     * Several checkpoints can have the same number, so this needs more than {@link Arrays#binarySearch(long[], long)}.
     */
    private static int findLast(long[] numbers, int size, long number) {
        int low = -1;
        int high = size;
        while (high - low > 1) {
            int middle = (low + high) >>> 1;
            if (numbers[middle] <= number) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return low;
    }

    /**
     * The entry of the list that the checkpoint belongs to.
     */
    int getEntry(int checkpoint) {
        return checkpoint * this.distance;
    }

    long getStart(int checkpoint) {
        return this.starts[checkpoint];
    }

    long getValue(int checkpoint) {
        return this.values[checkpoint];
    }

}
