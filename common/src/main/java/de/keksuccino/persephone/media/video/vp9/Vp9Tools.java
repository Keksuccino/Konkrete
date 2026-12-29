package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.vp9.filter.LoopFilter;
import de.keksuccino.persephone.media.video.vp9.parse.TileParser;
import de.keksuccino.persephone.media.video.vp9.recon.ReconstructionContext;

/**
 * The scratch objects of a thread for all kinds of tasks.
 */
final class Vp9Tools {

    final TileParser parser = new TileParser();
    final ReconstructionContext reconstruction = new ReconstructionContext();
    final LoopFilter loopFilter = new LoopFilter();

}
