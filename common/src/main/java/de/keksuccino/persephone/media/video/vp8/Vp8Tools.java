package de.keksuccino.persephone.media.video.vp8;

import de.keksuccino.persephone.media.video.vp8.filter.MacroblockFilter;
import de.keksuccino.persephone.media.video.vp8.parse.FrameParser;
import de.keksuccino.persephone.media.video.vp8.recon.ReconstructionContext;

/**
 * The scratch objects of a thread for all kinds of tasks.
 */
final class Vp8Tools {

    final FrameParser parser = new FrameParser();
    final ReconstructionContext reconstruction = new ReconstructionContext();
    final MacroblockFilter filter = new MacroblockFilter();

}
