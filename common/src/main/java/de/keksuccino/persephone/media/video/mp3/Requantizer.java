package de.keksuccino.persephone.media.video.mp3;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Calculates the real values of the lines out of the quantized ones (section 4.3.9), and brings the lines of short blocks into the order of {@link BandLayout} (section 4.3.10).<br><br>
 *
 * Everything that makes a band louder or quieter is a power of 2 with steps of 1.5 dB, which is 2 ^ (1/4). So all of it gets added up to one exponent, and a table has its factor.
 */
final class Requantizer {

    /** What the exponent has with a {@link GranuleInfo#globalGain} of 0 and nothing else. */
    private static final int BASE_EXPONENT = -210;
    /** Everything at its limit: a short block that is 7 * 12 dB quieter, and scale factors of MPEG-2 with 5 bits and steps of 6 dB. */
    private static final int MIN_EXPONENT = BASE_EXPONENT - (8 * 7) - (4 * (31 + 3));
    private static final int MAX_EXPONENT = BASE_EXPONENT + 255;
    /** 2 ^ (exponent / 4) for all possible exponents. */
    private static final float[] FACTORS = new float[(MAX_EXPONENT - MIN_EXPONENT) + 1];

    static {
        for (int i = 0; i < FACTORS.length; i++) FACTORS[i] = (float) Math.pow(2.0D, (i + MIN_EXPONENT) / 4.0D);
    }

    private Requantizer() {
    }

    /**
     * Calculates the spectrum of one channel.
     *
     * @param spectrum Gets the value of every line.
     * @return Behind the last line that can be different from 0.
     */
    static int apply(@NotNull QuantizedLines lines, @NotNull GranuleInfo info, @NotNull ScaleFactors scaleFactors, float @NotNull [] spectrum) {
        BandLayout layout = info.layout;
        int step = info.coarseScaleFactors ? 4 : 2;
        int end = 0;
        int band = 0;
        for (; (band < layout.longBands) && (layout.starts[band] < lines.end); band++) {
            int scaleFactor = scaleFactors.values[band];
            if (scaleFactors.preEmphasis) scaleFactor += ScaleFactors.PRE_EMPHASIS[band];
            float factor = FACTORS[((BASE_EXPONENT - MIN_EXPONENT) + info.globalGain) - (step * scaleFactor)];
            end = layout.starts[band + 1];
            for (int line = layout.starts[band]; line < end; line++) spectrum[line] = lines.values[line] * factor;
        }
        Arrays.fill(spectrum, end, spectrum.length, 0.0F);
        for (; (band < layout.count) && (layout.starts[band] < lines.end); band++) {
            int block = layout.blocks[band];
            float factor = FACTORS[((BASE_EXPONENT - MIN_EXPONENT) + info.globalGain) - (8 * info.blockGains[block]) - (step * scaleFactors.values[band])];
            int target = layout.getFirstLine(band);
            for (int line = layout.starts[band]; line < layout.starts[band + 1]; line++) {
                spectrum[target] = lines.values[line] * factor;
                target += 3;
            }
            // The lines of all three blocks are mixed, so this isn't the end of the band
            end = target;
        }
        return Math.min(end, spectrum.length);
    }

}
