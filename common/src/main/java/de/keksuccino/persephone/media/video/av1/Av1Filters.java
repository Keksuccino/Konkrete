package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.av1.filter.CdefFilter;
import de.keksuccino.persephone.media.video.av1.filter.DeblockFilter;
import de.keksuccino.persephone.media.video.av1.filter.LoopRestoration;
import de.keksuccino.persephone.media.video.av1.filter.SuperResolution;

/**
 * The loop filters of a thread for frames with one bit depth.
 */
final class Av1Filters {

    final DeblockFilter deblock;
    final CdefFilter cdef;
    final SuperResolution superResolution;
    final LoopRestoration restoration;

    Av1Filters(int bitDepth) {
        this.deblock = new DeblockFilter(bitDepth);
        this.cdef = new CdefFilter(bitDepth);
        this.superResolution = new SuperResolution(bitDepth);
        this.restoration = new LoopRestoration(bitDepth);
    }

}
