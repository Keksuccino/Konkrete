package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import org.jetbrains.annotations.NotNull;

/**
 * Filters many blocks with the same strengths at once (the CDEF filter process, section 7.15.3 of the specification). {@link CdefFilter} explains the terms.<br><br>
 *
 * Every block has its own direction, so it needs pixels from different places. A batch first collects the pixels of all blocks and their neighbors in arrays, and after that it calculates one filter tap after the
 * other for all of its blocks. See {@link CdefTaps} for why that's fast.
 */
interface CdefBatch {

    /** The most rows of blocks that fit into a batch. Has to be a multiple of 8. */
    int MAX_ROWS = 128;

    /**
     * Filters blocks and writes them into the picture.
     *
     * @param queue Has the blocks in its sorted arrays. A batch may change the {@link CdefQueue#kinds} of its own blocks.
     * @param start Index of the first block in these arrays.
     * @param blocks Number of blocks. All of their rows together are at most {@link #MAX_ROWS}.
     * @param damping The final damping of the plane for the bit depth.
     */
    void filter(@NotNull CdefSource source, @NotNull Av1Frame picture, @NotNull CdefQueue queue, int start, int blocks, int primaryStrength, int secondaryStrength, int damping);

}
