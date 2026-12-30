package de.keksuccino.persephone.media.video.decoder.job;

/**
 * Learns how long the frames of a video take, so {@link WorkPlan} knows it before they get decoded. That's a constant part plus one that grows with the square root of the size of their data. Newer frames count more than
 * older ones, because the content of the video, the speed of the computer and the {@link de.keksuccino.persephone.media.video.decoder.Degradation} change.<br><br>
 *
 * All times are nanoseconds of a single thread. Not thread-safe.
 */
final class FrameCosts {

    /** How much older frames count with every new one. The last 50 frames matter the most. */
    private static final double KEEP = 0.98D;
    /** For the first frames of a video. It's enough for a frame in 1080p. */
    private static final double DEFAULT_NANOS = 5_000_000.0D;
    /** Without a few frames, there is no way to tell the two parts apart. */
    private static final double MIN_FRAMES = 3.0D;

    // The sums for a linear regression, with the square root of the size as x and the time as y
    private double frames;
    private double sumX;
    private double sumXX;
    private double sumY;
    private double sumXY;

    /** The time that belongs to every frame, no matter how much data it has. */
    private double constantNanos = DEFAULT_NANOS;
    private double nanosPerRoot;

    // Only frames with a deadline
    private double pacedNanos;
    private double pacedDuration;

    /**
     * @param dataSize How many bytes the frame has.
     * @param nanos How long all of its tasks took together.
     */
    void learn(int dataSize, long nanos) {
        double x = Math.sqrt(dataSize);
        this.frames = (this.frames * KEEP) + 1.0D;
        this.sumX = (this.sumX * KEEP) + x;
        this.sumXX = (this.sumXX * KEEP) + (x * x);
        this.sumY = (this.sumY * KEEP) + nanos;
        this.sumXY = (this.sumXY * KEEP) + (x * nanos);
        // 0 if all frames have the same size
        double spread = (this.frames * this.sumXX) - (this.sumX * this.sumX);
        boolean comparable = (this.frames >= MIN_FRAMES) && (spread >= 1.0D);
        this.nanosPerRoot = comparable ? Math.max(0.0D, ((this.frames * this.sumXY) - (this.sumX * this.sumY)) / spread) : 0.0D;
        this.constantNanos = Math.max(0.0D, (this.sumY - (this.nanosPerRoot * this.sumX)) / this.frames);
    }

    double estimateNanos(int dataSize) {
        return this.constantNanos + (this.nanosPerRoot * Math.sqrt(dataSize));
    }

    /**
     * Counts a frame for {@link #getLoad()}.
     *
     * @param duration For how long the frame is on screen, in any unit. 0 for hidden ones.
     */
    void addPacedFrame(long nanos, long duration) {
        this.pacedNanos = (this.pacedNanos * KEEP) + nanos;
        this.pacedDuration = (this.pacedDuration * KEEP) + duration;
    }

    /**
     * How long decoding takes on average for one unit of the time that the pictures are on screen, or 0 if nothing is known yet.
     */
    double getLoad() {
        return (this.pacedDuration > 0.0D) ? (this.pacedNanos / this.pacedDuration) : 0.0D;
    }

}
