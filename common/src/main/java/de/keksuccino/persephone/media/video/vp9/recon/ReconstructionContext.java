package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;

/**
 * The state of one reconstruction thread: the superblock it works on and its scratch objects. {@code Vp9FrameJob} sets the public fields before every superblock.
 */
public final class ReconstructionContext {

    final InverseTransform transform = new InverseTransform();
    final IntraReconstructor intra = new IntraReconstructor();
    final InterReconstructor inter = new InterReconstructor();

    public DecodingFrame frame;
    /** The picture of {@link #frame}. */
    public Vp9Frame picture;
    /** Position of the superblock in units of 8 luma pixels. */
    public int superblockMiRow;
    public int superblockMiCol;
    /**
     * Where the tile of the superblock starts, in units of 8 luma pixels (MiColStart). Intra prediction never uses pixels of the tile on the left, so blocks at this position count as blocks without a
     * left neighbor.
     */
    public int tileMiColStart;

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    public void clearFrame() {
        this.frame = null;
        this.picture = null;
        this.inter.clearFrame();
    }

}
