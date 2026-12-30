package de.keksuccino.persephone.media.subtitle.tx3g;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * A rectangle inside of a text track, in units of the track. (0, 0) is the top left corner of the track.
 */
record TextBox(int top, int left, int bottom, int right) {

    static final int SIZE = 4 * Short.BYTES;

    @NotNull
    static TextBox read(@NotNull ByteBuffer source) {
        return new TextBox(source.getShort(), source.getShort(), source.getShort(), source.getShort());
    }

    /**
     * Many programs only write zeros, which means that nobody has chosen a box.
     */
    boolean isEmpty() {
        return (this.top >= this.bottom) || (this.left >= this.right);
    }

}
