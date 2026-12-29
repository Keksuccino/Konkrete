package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.decoder.BitReader;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the settings of the segments (segmentation_params, section 6.2.11 of the specification).<br><br>
 *
 * A frame can put every block into one of 8 segments. A segment can have features, which are settings that only count for its blocks: its own quantizer, its own loop filter level, a fixed reference
 * frame, or no coefficients at all. For example, that's how an encoder gives a part of the picture a better quality.<br><br>
 *
 * The features stay the same for later frames until one of them has new ones, which replace all old ones. That also counts if segmentation is off for some frames in between. So every parser needs its
 * own object.
 */
final class SegmentationParams {

    private static final int MAX_PROB = 255;
    // segmentation_feature_bits and segmentation_feature_signed
    private static final int[] FEATURE_BITS = {8, 6, 2, 0};
    private static final boolean[] FEATURE_SIGNED = {true, true, false, false};

    private final byte[] featureEnabled = new byte[Vp9Constants.MAX_SEGMENTS];
    private final short[] featureData = new short[Vp9Constants.MAX_SEGMENTS * Vp9Constants.SEG_LVL_MAX];
    private boolean absOrDeltaUpdate;

    /**
     * Removes all features (the part of setup_past_independence for the segments). Has to get called before {@link #parse} for every independent frame.
     */
    void reset() {
        this.clearFeatures();
        this.absOrDeltaUpdate = false;
    }

    private void clearFeatures() {
        Arrays.fill(this.featureEnabled, (byte) 0);
        Arrays.fill(this.featureData, (short) 0);
    }

    /**
     * Reads the settings, and writes them into the header together with the features that are still there from older frames.
     */
    void parse(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        header.segmentationEnabled = bits.readFlag();
        if (!header.segmentationEnabled) return;
        header.segmentationUpdateMap = bits.readFlag();
        if (header.segmentationUpdateMap) {
            readProbabilities(bits, header.segmentationTreeProbs, true);
            header.segmentationTemporalUpdate = bits.readFlag();
            readProbabilities(bits, header.segmentationPredProbs, header.segmentationTemporalUpdate);
        }
        boolean updateData = bits.readFlag();
        if (updateData) this.readFeatures(bits);
        header.segmentationAbsOrDeltaUpdate = this.absOrDeltaUpdate;
        System.arraycopy(this.featureEnabled, 0, header.featureEnabled, 0, this.featureEnabled.length);
        System.arraycopy(this.featureData, 0, header.featureData, 0, this.featureData.length);
    }

    /** Reads probabilities that can be left out (read_prob). They are 255 then. */
    private static void readProbabilities(BitReader bits, byte[] probabilities, boolean present) throws VideoFormatException {
        for (int i = 0; i < probabilities.length; i++) {
            probabilities[i] = (byte) ((present && bits.readFlag()) ? bits.readBits(8) : MAX_PROB);
        }
    }

    private void readFeatures(BitReader bits) throws VideoFormatException {
        this.absOrDeltaUpdate = bits.readFlag();
        this.clearFeatures();
        for (int segment = 0; segment < Vp9Constants.MAX_SEGMENTS; segment++) {
            for (int feature = 0; feature < Vp9Constants.SEG_LVL_MAX; feature++) {
                boolean enabled = bits.readFlag();
                if (!enabled) continue;
                this.featureEnabled[segment] |= (byte) (1 << feature);
                int value = bits.readBits(FEATURE_BITS[feature]);
                if (FEATURE_SIGNED[feature] && bits.readFlag()) value = -value;
                this.featureData[(segment * Vp9Constants.SEG_LVL_MAX) + feature] = (short) value;
            }
        }
    }

}
