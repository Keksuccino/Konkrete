package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * What inter prediction needs to know about the reference frames of a frame. Arrays use the reference frame as index (LAST_FRAME = 1 to ALTREF_FRAME = 3).
 */
public final class InterFrameInfo {

    /** xScale and yScale of reference frames with the same size as the current frame. */
    private static final int NO_SCALE = 1 << 14;

    /** The reference frames, also the ones that aren't {@link #isValid valid}. */
    final Vp9Frame[] pictures = new Vp9Frame[4];
    /** Position of the last column and the last row that exist, at reference frame * 2 for luma and + 1 for chroma. */
    final int[] lastX = new int[4 * 2];
    final int[] lastY = new int[4 * 2];
    /** xScale and yScale: size of the reference frame relative to the current frame, see {@link #NO_SCALE}. Only set for {@link #isValid valid} ones. */
    final int[] scaleX = new int[4];
    final int[] scaleY = new int[4];
    private final boolean[] valid = new boolean[4];

    /**
     * Calculates the sizes and scales of the reference frames, and checks which ones the frame can use. Has to get called before the first block of a frame gets parsed, because the parser already
     * needs to know which ones are scaled.
     */
    public void prepare(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        for (int i = Vp9Constants.LAST_FRAME; i <= Vp9Constants.ALTREF_FRAME; i++) {
            Vp9Frame reference = frame.references[i];
            this.pictures[i] = reference;
            this.valid[i] = (reference != null) && header.canUseReference(reference.width, reference.height);
            if (!this.valid[i]) continue;
            this.lastX[i * 2] = reference.width - 1;
            this.lastY[i * 2] = reference.height - 1;
            this.lastX[(i * 2) + 1] = reference.format.planeWidth(1, reference.width) - 1;
            this.lastY[(i * 2) + 1] = reference.format.planeHeight(1, reference.height) - 1;
            this.scaleX[i] = (reference.width << 14) / header.frameWidth;
            this.scaleY[i] = (reference.height << 14) / header.frameHeight;
        }
    }

    /**
     * If blocks can use a reference frame. It has to exist, and its size must not be too different from the one of the current frame.
     */
    public boolean isValid(int refFrame) {
        return this.valid[refFrame];
    }

    /**
     * If a reference frame has another size than the current frame. Only means something if it's {@link #isValid valid}, otherwise the answer comes from an older frame.
     */
    public boolean isScaled(int refFrame) {
        return (this.scaleX[refFrame] != NO_SCALE) || (this.scaleY[refFrame] != NO_SCALE);
    }

    /**
     * Forgets the reference frames. Has to get called after decoding, because this object lives longer than they do, and would keep their memory alive.
     */
    public void clearPictures() {
        Arrays.fill(this.pictures, null);
    }

}
