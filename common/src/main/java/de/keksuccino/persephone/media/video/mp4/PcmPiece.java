package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.pcm.PcmFormat;

/**
 * Divides the samples of a PCM track into pieces with a good size for packets. Most files have a sample for every single moment, so 48000 per second, and reading them one by one would be very slow.
 * Others have samples of several seconds, which are too long for the decoder. So a piece either has many small samples, or it's a part of a large one.
 */
final class PcmPiece {

    private final long maxSize;
    /** How many samples end with this piece. 0 if it's a part of a sample that still has more. */
    int samples;
    /** Where the next piece starts in its first sample, in bytes. 0 if it's the start of a new one. */
    long nextOffset;
    /** In bytes. */
    long size;
    /** How much later than its first sample the piece starts, in ticks of the track. */
    long delay;
    /** In ticks of the track. */
    long duration;

    /**
     * @param frameSize How many bytes belong to the same moment.
     */
    PcmPiece(int frameSize) {
        this.maxSize = (long) PcmFormat.MAX_SAMPLES_PER_PACKET * frameSize;
    }

    /**
     * How many samples of the given size a piece can have at most.
     *
     * @param sampleSize In bytes, more than 0.
     */
    int getMaxSamples(long sampleSize) {
        return (int) Math.max(1L, this.maxSize / sampleSize);
    }

    /**
     * Chooses the next piece.
     *
     * @param offset The {@link #nextOffset} of the piece before.
     * @param sampleSize Size of the current sample in bytes, more than 0.
     * @param sampleDuration Duration of the current sample in ticks of the track.
     * @param samples How many samples with this size and duration are directly behind each other, including the current one. At least 1.
     */
    void choose(long offset, long sampleSize, long sampleDuration, long samples) {
        if (sampleSize <= this.maxSize) {
            this.samples = (int) Math.min(samples, this.getMaxSamples(sampleSize));
            this.nextOffset = 0;
            this.size = this.samples * sampleSize;
            this.delay = 0;
            this.duration = this.samples * sampleDuration;
        } else {
            this.size = Math.min(this.maxSize, sampleSize - offset);
            long end = offset + this.size;
            this.samples = (end < sampleSize) ? 0 : 1;
            this.nextOffset = (end < sampleSize) ? end : 0;
            this.delay = scale(sampleDuration, offset, sampleSize);
            this.duration = scale(sampleDuration, end, sampleSize) - this.delay;
        }
    }

    /**
     * Without an overflow, because broken files can have any duration.
     */
    private static long scale(long duration, long part, long whole) {
        return (long) ((double) duration * part / whole);
    }

}
