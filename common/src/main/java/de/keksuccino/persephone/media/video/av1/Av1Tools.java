package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.av1.filter.CdefFilter;
import de.keksuccino.persephone.media.video.av1.filter.DeblockFilter;
import de.keksuccino.persephone.media.video.av1.filter.LoopRestoration;
import de.keksuccino.persephone.media.video.av1.filter.SuperResolution;
import de.keksuccino.persephone.media.video.av1.parse.TileParser;
import de.keksuccino.persephone.media.video.av1.recon.ReconstructionContext;

/**
 * The scratch objects of a thread for all kinds of tasks.
 */
final class Av1Tools {

    final ReconstructionContext reconstruction = new ReconstructionContext();
    final TileParser parser = new TileParser();
    final DeblockFilter deblock = new DeblockFilter();
    final CdefFilter cdef = new CdefFilter();
    final SuperResolution superResolution = new SuperResolution();
    final LoopRestoration restoration = new LoopRestoration();

}
