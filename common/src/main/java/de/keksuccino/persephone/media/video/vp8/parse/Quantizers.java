package de.keksuccino.persephone.media.video.vp8.parse;

import de.keksuccino.persephone.media.video.vp8.Vp8Constants;
import de.keksuccino.persephone.media.video.vp8.Vp8Tables;
import de.keksuccino.persephone.media.video.vp8.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * The factors that the coefficients of a frame get multiplied with (section 14.1 of RFC 6386).
 */
final class Quantizers {

    // Positions in the values of a segment
    static final int Y_DC = 0;
    static final int Y_AC = 1;
    static final int Y2_DC = 2;
    static final int Y2_AC = 3;
    static final int UV_DC = 4;
    static final int UV_AC = 5;
    /** Number of values per segment. */
    static final int SEGMENT_SIZE = 6;

    private static final int MIN_Y2_AC = 8;
    private static final int MAX_UV_DC = 132;

    /** The values of all segments, at {@code segment * SEGMENT_SIZE + position}. */
    final int[] values = new int[Vp8Constants.SEGMENTS * SEGMENT_SIZE];

    void startFrame(@NotNull FrameHeader header) {
        for (int segment = 0; segment < Vp8Constants.SEGMENTS; segment++) {
            int index = header.quantizerIndexes[segment];
            int offset = segment * SEGMENT_SIZE;
            this.values[offset + Y_DC] = lookUp(Vp8Tables.DC_QUANTIZERS, index + header.yDcDelta);
            this.values[offset + Y_AC] = lookUp(Vp8Tables.AC_QUANTIZERS, index);
            this.values[offset + Y2_DC] = lookUp(Vp8Tables.DC_QUANTIZERS, index + header.y2DcDelta) * 2;
            this.values[offset + Y2_AC] = Math.max(MIN_Y2_AC, (lookUp(Vp8Tables.AC_QUANTIZERS, index + header.y2AcDelta) * 155) / 100);
            this.values[offset + UV_DC] = Math.min(MAX_UV_DC, lookUp(Vp8Tables.DC_QUANTIZERS, index + header.uvDcDelta));
            this.values[offset + UV_AC] = lookUp(Vp8Tables.AC_QUANTIZERS, index + header.uvAcDelta);
        }
    }

    private static int lookUp(short[] table, int index) {
        return table[Math.max(0, Math.min(table.length - 1, index))];
    }

}
