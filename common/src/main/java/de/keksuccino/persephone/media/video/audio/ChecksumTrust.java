package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.ApiStatus;

/**
 * Decides what a wrong checksum of a frame means. Normally the frame is broken, and playing it would be loud noise. But there are also programs that calculate the checksums of all their frames wrong,
 * and those files have to play like all others. So a decoder asks this class for every frame, and only gets told to leave a frame out if the checksums of the track make sense. Not thread-safe.<br><br>
 *
 * Checksums have 16 bits, so in a file with only wrong ones, about one of 65536 is right by accident. That's one every half hour. Because of that, a single right checksum doesn't prove anything, only
 * several in a row do.
 */
@ApiStatus.Internal
public final class ChecksumTrust {

    /** That many right ones in a row aren't an accident. */
    private static final int MIN_RIGHT = 2;
    /** With more wrong ones in a row, the rest of the track probably comes from another program, for example because files got joined. */
    private static final int MAX_WRONG = 4;

    /** If the checksums of the track make sense. A track that starts with a wrong one probably only has wrong ones. */
    private boolean trusted;
    /** The number of frames in a row that say the opposite of {@link #trusted}. */
    private int contradictions;

    /**
     * Has to be called once for every frame with a checksum, in their order.
     *
     * @param right If the checksum of the frame is right.
     * @return False if the frame is broken.
     */
    public boolean isIntact(boolean right) {
        if (right == this.trusted) {
            this.contradictions = 0;
            return true;
        }
        this.contradictions++;
        if (this.contradictions >= (this.trusted ? (MAX_WRONG + 1) : MIN_RIGHT)) {
            this.trusted = right;
            this.contradictions = 0;
        }
        return right || !this.trusted;
    }

}
