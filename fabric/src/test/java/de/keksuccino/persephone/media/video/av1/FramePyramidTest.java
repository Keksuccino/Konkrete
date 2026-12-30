package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FramePyramidTest {

    private static final int ORDER_HINT_BITS = 7;

    private final FramePyramid pyramid = new FramePyramid();
    private final SequenceHeader sequence = new SequenceHeader();

    FramePyramidTest() {
        this.sequence.enableOrderHint = true;
        this.sequence.orderHintBits = ORDER_HINT_BITS;
    }

    @Test
    void onlyFramesWithACloseReferenceAreInTheLowerLayers() {
        assertFalse(this.add(this.intra(0, Av1Constants.KEY_FRAME)));
        assertFalse(this.add(this.inter(16, 0)));
        assertFalse(this.add(this.inter(8, 0, 16)));
        assertFalse(this.add(this.inter(5, 0, 16)));
        assertTrue(this.add(this.inter(4, 0, 8)));
        assertTrue(this.add(this.inter(2, 0, 4)));
        assertTrue(this.add(this.inter(12, 8, 16)));
        assertFalse(this.add(this.intra(13, Av1Constants.INTRA_ONLY_FRAME)));
        assertTrue(this.add(this.inter(14, 12, 16)));
    }

    /** Order hints start at 0 again after a while. */
    @Test
    void distancesWorkAcrossTheEndOfTheOrderHints() {
        int end = 1 << ORDER_HINT_BITS;
        assertFalse(this.add(this.inter(4, end - 4)));
        assertTrue(this.add(this.inter(0, end - 4, 4)));
    }

    @Test
    void videosWithoutAPyramidKeepAllFilters() {
        this.add(this.intra(0, Av1Constants.KEY_FRAME));
        for (int i = 1; i < 300; i++) assertFalse(this.add(this.inter(i % (1 << ORDER_HINT_BITS), (i - 1) % (1 << ORDER_HINT_BITS))));
    }

    /** Otherwise, the errors would add up when a video stops using pyramids, because the next key frame can be minutes away. */
    @Test
    void theLowerLayersEndSoonAfterThePyramid() {
        this.add(this.inter(16, 0));
        int lowerLayers = 0;
        for (int i = 17; i < 100; i++) {
            if (this.add(this.inter(i, i - 1))) lowerLayers++;
        }
        assertTrue(lowerLayers >= 32);
        assertTrue(lowerLayers <= 40);
        assertFalse(this.add(this.inter(101, 100)));
    }

    @Test
    void aKeyFrameEndsThePyramid() {
        this.add(this.inter(16, 0));
        assertTrue(this.add(this.inter(15, 16)));
        this.add(this.intra(17, Av1Constants.KEY_FRAME));
        assertFalse(this.add(this.inter(18, 17)));
    }

    @Test
    void withoutOrderHintsNobodyKnowsTheLayers() {
        this.sequence.enableOrderHint = false;
        assertFalse(this.add(this.inter(16, 0)));
        assertFalse(this.add(this.inter(15, 16)));
    }

    private boolean add(@NotNull FrameHeader header) {
        return this.pyramid.isInLowerLayers(header);
    }

    @NotNull
    private FrameHeader intra(int orderHint, int frameType) {
        FrameHeader header = new FrameHeader(this.sequence);
        header.frameType = frameType;
        header.frameIsIntra = true;
        header.orderHint = orderHint;
        return header;
    }

    /**
     * @param references The order hints of the reference frames. The last one also fills the remaining entries.
     */
    @NotNull
    private FrameHeader inter(int orderHint, int @NotNull ... references) {
        FrameHeader header = this.intra(orderHint, Av1Constants.INTER_FRAME);
        header.frameIsIntra = false;
        Arrays.fill(header.orderHints, references[references.length - 1]);
        System.arraycopy(references, 0, header.orderHints, Av1Constants.LAST_FRAME, references.length);
        return header;
    }

}
