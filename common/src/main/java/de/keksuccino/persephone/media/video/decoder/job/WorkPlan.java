package de.keksuccino.persephone.media.video.decoder.job;

import java.util.Arrays;

/**
 * Finds out how many threads have to work so that all frames get finished in time, and how long new work would take. {@link DecoderThreads} fills it again after every task, so a wrong estimate gets corrected a few milliseconds
 * later. The number of threads only matters if it's {@linkplain DecoderThreads#limited limited}, everything else counts on every computer.<br><br>
 *
 * For every deadline, all work that has to be done until then gets divided by the time that is left. The largest result counts, because the threads have to be enough for the hardest part. That way, a key frame that
 * needs ten times as long as other frames already gets more threads while the frames in front of it are still in the works.<br><br>
 *
 * All times are nanoseconds of a single thread. Not thread-safe.
 */
final class WorkPlan {

    /** The plan expects that everything takes this much longer. Threads can't always share the work perfectly, and the times are only estimates. */
    static final double MARGIN = 1.3D;

    private double[] work = new double[0];
    /** The time that is left until the deadline of each piece of work. Sorted, so the most urgent one comes first. */
    private double[] timeLeft = new double[0];
    private int size;
    private double urgentWork;
    private boolean urgent;

    /**
     * Has to get called before {@link #add}, which can't allocate memory, because the workers call it.
     *
     * @param size How many pieces of work the plan has to have space for.
     */
    void reserve(int size) {
        double[] work = this.work;
        double[] timeLeft = this.timeLeft;
        if (work.length >= size) return;
        work = Arrays.copyOf(work, size);
        timeLeft = Arrays.copyOf(timeLeft, size);
        // Only if there was enough memory for both
        this.work = work;
        this.timeLeft = timeLeft;
    }

    /**
     * Removes everything, so the plan can get filled again.
     */
    void clear() {
        this.size = 0;
        this.urgentWork = 0.0D;
        this.urgent = false;
    }

    /**
     * Adds work without a deadline, which should be done as soon as possible.
     */
    void addUrgent(double nanos) {
        this.urgentWork += nanos;
        this.urgent = true;
    }

    /**
     * @param timeLeft Nanoseconds until the work has to be done. Negative if it's late already.
     */
    void add(double nanos, double timeLeft) {
        int index = this.size++;
        for (; (index > 0) && (this.timeLeft[index - 1] > timeLeft); index--) {
            this.work[index] = this.work[index - 1];
            this.timeLeft[index] = this.timeLeft[index - 1];
        }
        this.work[index] = nanos;
        this.timeLeft[index] = timeLeft;
    }

    /**
     * Two threads would often need less energy than one, up to a third for videos with 24 pictures per second, because each core can run slower then. But next to a busy game, the second thread makes
     * the longest frames of the game a fifth to a third longer. Nobody here knows what the game needs, and the number of cores doesn't tell it either, so the smallest number always wins.
     *
     * @return The smallest number of threads that is enough, or the highest one if even that is too slow or if something is urgent. At least 1, also for an empty plan.
     */
    int findThreads(int maxThreads) {
        if (this.urgent) return maxThreads;
        double threads = 1.0D;
        double sum = 0.0D;
        for (int i = 0; i < this.size; i++) {
            sum += this.work[i] * MARGIN;
            if (sum >= (this.timeLeft[i] * maxThreads)) return maxThreads;
            threads = Math.max(threads, sum / this.timeLeft[i]);
        }
        return (int) Math.ceil(threads);
    }

    /**
     * How long that many threads need until some more work is done. Only what comes before it counts, because the threads always do the work with the next deadline first, and work without a deadline comes last.
     *
     * @param timeLeft Nanoseconds until the deadline of that work, or {@link ThreadedDecoder#NO_DEADLINE}.
     */
    double estimateNanos(double moreWork, double timeLeft, int threads) {
        double nanos = moreWork;
        if (timeLeft == ThreadedDecoder.NO_DEADLINE) nanos += this.urgentWork;
        for (int i = 0; (i < this.size) && (this.timeLeft[i] <= timeLeft); i++) nanos += this.work[i];
        return (nanos * MARGIN) / threads;
    }

}
