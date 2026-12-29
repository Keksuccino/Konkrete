package de.keksuccino.persephone.media.video.vp8.recon;

import de.keksuccino.persephone.media.video.vp8.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp8.frame.Vp8Frame;

/**
 * The state of one reconstruction thread: the frame it works on and its scratch objects.
 */
public final class ReconstructionContext {

    final InterPredictor inter = new InterPredictor();
    final MacroblockResidual residual = new MacroblockResidual();

    public DecodingFrame frame;
    /** The picture of {@link #frame}. */
    public Vp8Frame picture;

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    public void clearFrame() {
        this.frame = null;
        this.picture = null;
        this.inter.clearFrame();
    }

}
