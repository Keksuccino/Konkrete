package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.frame.ParsedState;
import de.keksuccino.persephone.media.video.vp9.frame.StatePool;
import org.jetbrains.annotations.NotNull;

/**
 * The segment ids of a frame, which later frames can use too (PrevSegmentIds of the specification). One entry per 8x8 luma pixels at {@code miRow * miCols + miCol}.
 */
public final class SegmentIdMap extends ParsedState {

    byte @NotNull [] ids = new byte[0];

    public SegmentIdMap(@NotNull StatePool<SegmentIdMap> pool) {
        super(pool);
    }

    /**
     * Makes room for a frame. The parser writes all entries.
     */
    public void prepare(int size) {
        if (this.ids.length < size) this.ids = new byte[size];
    }

}
