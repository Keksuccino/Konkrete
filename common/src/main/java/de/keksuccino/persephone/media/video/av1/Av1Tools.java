package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.av1.parse.TileParser;
import de.keksuccino.persephone.media.video.av1.recon.ReconstructionContext;
import org.jetbrains.annotations.NotNull;

/**
 * The scratch objects of a worker thread for all kinds of tasks. Every thread only has one of these, and all AV1 decoders share it.<br><br>
 *
 * So an object in here must not hold on to a frame after a task. If it needs links to a frame while it works, {@link #clearFrame()} has to clear them. Otherwise, a sleeping thread keeps the
 * memory of that frame alive.
 */
final class Av1Tools {

    final TileParser parser = new TileParser();
    /** With {@code (bit depth - 8) / 2} as index, NULL until the thread needs them. Most games never have videos with more than one or two different bit depths. */
    private final ReconstructionContext[] reconstructions = new ReconstructionContext[3];
    private final Av1Filters[] filters = new Av1Filters[3];

    @NotNull
    ReconstructionContext getReconstruction(int bitDepth) {
        int index = (bitDepth - 8) >> 1;
        if (this.reconstructions[index] == null) this.reconstructions[index] = new ReconstructionContext(bitDepth);
        return this.reconstructions[index];
    }

    @NotNull
    Av1Filters getFilters(int bitDepth) {
        int index = (bitDepth - 8) >> 1;
        if (this.filters[index] == null) this.filters[index] = new Av1Filters(bitDepth);
        return this.filters[index];
    }

    /**
     * Forgets the frames of the last task.
     */
    void clearFrame() {
        this.parser.clearFrame();
        for (ReconstructionContext reconstruction : this.reconstructions) {
            if (reconstruction != null) reconstruction.clearFrame();
        }
        for (Av1Filters filters : this.filters) {
            if (filters != null) filters.cdef.clearFrame();
        }
    }

}
