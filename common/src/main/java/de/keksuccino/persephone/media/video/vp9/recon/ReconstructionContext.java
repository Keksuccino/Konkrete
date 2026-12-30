package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import org.jetbrains.annotations.NotNull;

/**
 * The state of one reconstruction thread: the superblock it works on and its scratch objects. {@code Vp9FrameJob} calls {@link #startRow} for every superblock row, and sets the public fields before
 * every superblock.<br><br>
 *
 * The object is only for frames with one bit depth. It decides which kernels do the calculations with pixels, everything else in this package is the same for all of them.
 */
public final class ReconstructionContext {

    final ResidualKernels residual;
    final IntraReconstructor intra;
    final InterReconstructor inter;
    /** {@link PixelFormat#pixelShift()} of all frames. */
    final int pixelShift;

    DecodingFrame frame;
    /** The picture of {@link #frame}. */
    Vp9Frame picture;
    /** Base 2 logarithm of the number of 4x4 chroma blocks per 8 luma pixels: 0 if the planes only have half of the width or height, otherwise 1. For luma, it's always 1. */
    int chromaUnitShiftX;
    int chromaUnitShiftY;
    /** Position of the superblock in units of 8 luma pixels. */
    int superblockMiRow;
    public int superblockMiCol;
    /**
     * Where the tile of the superblock starts, in units of 8 luma pixels (MiColStart). Intra prediction never uses pixels of the tile on the left, so blocks at this position count as blocks without a
     * left neighbor.
     */
    public int tileMiColStart;

    /**
     * @param bitDepth Bits per pixel of all frames that the object gets used for: 8, 10 or 12.
     */
    public ReconstructionContext(int bitDepth) {
        boolean bytes = bitDepth == 8;
        this.pixelShift = bytes ? 0 : 1;
        this.residual = bytes ? new ByteResidualKernels() : new ShortResidualKernels(bitDepth);
        this.intra = new IntraReconstructor(bytes ? new ByteIntraKernels() : new ShortIntraKernels(bitDepth), this.pixelShift);
        this.inter = new InterReconstructor(bytes ? new ByteInterKernels() : new ShortInterKernels(bitDepth), this.pixelShift);
    }

    /**
     * Starts with a row of superblocks.
     *
     * @param frame Has to be {@link DecodingFrame#prepare prepared} already.
     * @param row The number of the superblock row.
     */
    public void startRow(@NotNull DecodingFrame frame, int row) {
        PixelFormat format = frame.picture.format;
        this.frame = frame;
        this.picture = frame.picture;
        this.chromaUnitShiftX = 1 - format.chromaShiftX();
        this.chromaUnitShiftY = 1 - format.chromaShiftY();
        this.superblockMiRow = row * 8;
    }

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    public void clearFrame() {
        this.frame = null;
        this.picture = null;
        this.inter.clearFrame();
    }

}
