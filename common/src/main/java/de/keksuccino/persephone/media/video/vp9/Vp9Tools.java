package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.vp9.filter.LoopFilter;
import de.keksuccino.persephone.media.video.vp9.parse.TileParser;
import de.keksuccino.persephone.media.video.vp9.recon.ReconstructionContext;

/**
 * The scratch objects of a worker thread for all kinds of tasks. Every thread only has one of these, and all VP9 decoders share it.<br><br>
 *
 * So an object in here must not hold on to a frame after a task. If it needs links to a frame while it works, {@link Vp9FrameJob#clearTools} has to clear them. Otherwise, a sleeping thread keeps the
 * memory of that frame alive.
 */
final class Vp9Tools {

    final TileParser parser = new TileParser();
    final ReconstructionContext reconstruction = new ReconstructionContext();
    final LoopFilter loopFilter = new LoopFilter();

}
