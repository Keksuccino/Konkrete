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

}
