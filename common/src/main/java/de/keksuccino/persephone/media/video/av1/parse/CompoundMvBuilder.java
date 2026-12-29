package de.keksuccino.persephone.media.video.av1.parse;

/**
 * Builds candidates for blocks with two reference frames out of motion vectors that neighbor blocks use for any reference frame. It's the part of the extra search process
 * (section 7.10.2.12 and 7.10.2.13 of the specification) that only compound blocks need.
 */
final class CompoundMvBuilder {

    // RefIdMvs, RefIdCount, RefDiffMvs and RefDiffCount: 2 entries for the first and 2 for the second reference frame of the block
    private final int[] sameReferenceMvs = new int[4];
    private final int[] sameReferenceCounts = new int[2];
    private final int[] otherReferenceMvs = new int[4];
    private final int[] otherReferenceCounts = new int[2];

    /**
     * Forgets the motion vectors of the last block. Has to get called before the first {@link #add} of every block.
     */
    void clear() {
        this.sameReferenceCounts[0] = 0;
        this.sameReferenceCounts[1] = 0;
        this.otherReferenceCounts[0] = 0;
        this.otherReferenceCounts[1] = 0;
    }

    /**
     * Adds a motion vector of a neighbor block for one of the two reference frames of the block. There is only room for the first two with the same reference frame and the
     * first two others, more get ignored. So the order of the calls matters. A third one with the same reference frame counts as one of the others.
     *
     * @param list 0 for the first and 1 for the second reference frame of the block.
     * @param sameReference If the neighbor uses the motion vector for the same reference frame.
     * @param mv Packed. It already has to point into the direction of the reference frame of the block, see {@link MvPredictor#alignDirection}.
     */
    void add(int list, boolean sameReference, int mv) {
        int same = this.sameReferenceCounts[list];
        int other = this.otherReferenceCounts[list];
        if (sameReference && (same < 2)) {
            this.sameReferenceMvs[(list * 2) + same] = mv;
            this.sameReferenceCounts[list] = same + 1;
        } else if (other < 2) {
            this.otherReferenceMvs[(list * 2) + other] = mv;
            this.otherReferenceCounts[list] = other + 1;
        }
    }

    /**
     * An entry of combinedMvs: motion vectors with the same reference frame come first, then the ones with other reference frames, then the global motion vector.
     *
     * @param index 0 or 1.
     */
    int get(int list, int index, int globalMv) {
        int count = this.sameReferenceCounts[list];
        if (index < count) return this.sameReferenceMvs[(list * 2) + index];
        if ((index - count) < this.otherReferenceCounts[list]) return this.otherReferenceMvs[(list * 2) + index - count];
        return globalMv;
    }

}
