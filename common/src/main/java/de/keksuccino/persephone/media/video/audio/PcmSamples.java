package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.ApiStatus;

/**
 * Turns the exact samples of audio decoders into the 16-bit ones that get played.
 */
@ApiStatus.Internal
public final class PcmSamples {

    private PcmSamples() {
    }

    /**
     * Rounds a sample to 16 bits. NaN, which broken files can cause, becomes silence.
     *
     * @param value -32768 to 32767. Everything outside gets cut off.
     */
    public static short toSample(float value) {
        // Broken files can cause infinite and NaN values. The cast turns NaN into 0, that's silence
        int sample = (int) Math.floor(value + 0.5F);
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample));
    }

    /**
     * Converts a whole number to 16 bits. More bits get rounded to the nearest value, and fewer bits get zeros behind them.
     *
     * @param value The sample as a normal signed number. Everything outside of the range of the bits gets cut off.
     * @param bits 1 to 32.
     */
    public static short toSample(int value, int bits) {
        if (bits > 16) {
            // Adding half a step before the shift would overflow with 32 bits. So this keeps one bit more, and rounds with it
            int sample = ((value >> (bits - 17)) + 1) >> 1;
            return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample));
        }
        // The limits come first, because the shift could lose the upper bits
        int limit = 1 << (bits - 1);
        return (short) (Math.max(-limit, Math.min(limit - 1, value)) << (16 - bits));
    }

}
