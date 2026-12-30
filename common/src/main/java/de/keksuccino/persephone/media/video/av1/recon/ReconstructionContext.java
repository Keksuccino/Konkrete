package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;

/**
 * The state of one reconstruction thread: the superblock it works on and its scratch objects.<br><br>
 *
 * The object is only for frames with one bit depth. It decides which kernels do the calculations with pixels, everything else in this package is the same for all of them.
 */
public final class ReconstructionContext {

    final DecodedBlocks decoded = new DecodedBlocks();
    final ResidualKernels residual;
    final IntraReconstructor intra;
    final InterReconstructor inter;
    /** {@link PixelFormat#pixelShift()} of all frames: turns a number of pixels into a number of bytes. */
    final int pixelShift;

    DecodingFrame frame;
    /** The picture of {@link #frame}. */
    Av1Frame picture;
    /** The chroma subsampling of {@link #picture}: 1 if the chroma planes have half the width (X) or half the height (Y) of the luma plane, otherwise 0. */
    int chromaShiftX;
    int chromaShiftY;
    /** Position of the superblock in units of 4 luma pixels. */
    public int superblockMiRow;
    public int superblockMiCol;
    /** The tile of the superblock: the end of its rows, and the start and end of its columns (MiRowEnd, MiColStart and MiColEnd). In units of 4 luma pixels, both ends are exclusive. */
    public int tileMiRowEnd;
    public int tileMiColStart;
    public int tileMiColEnd;

    /**
     * @param bitDepth Bits per pixel of all frames that the object gets used for.
     */
    public ReconstructionContext(int bitDepth) {
        boolean bytes = bitDepth == 8;
        this.pixelShift = bytes ? 0 : 1;
        this.residual = bytes ? new ByteResidualKernels() : new ShortResidualKernels(bitDepth);
        this.intra = new IntraReconstructor(bytes ? new ByteIntraKernels() : new ShortIntraKernels(bitDepth), this.pixelShift);
        this.inter = new InterReconstructor(bytes ? new ByteInterKernels() : new ShortInterKernels(bitDepth), this.pixelShift);
    }

    /**
     * Sets the frame and everything that belongs to it.
     */
    public void setFrame(@NotNull DecodingFrame frame, @NotNull Av1Frame picture) {
        PixelFormat format = picture.format;
        this.frame = frame;
        this.picture = picture;
        this.chromaShiftX = format.chromaShiftX();
        this.chromaShiftY = format.chromaShiftY();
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
