package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.Attachments;
import java.util.Arrays;

/**
 * The state tables of <code>kerx</code> and <code>kern</code>, which change distances depending on several letters, and put marks on letters.
 */
final class KerningMachine extends StateMachine {

    /** Formats of subtables. */
    static final int CONTEXTUAL = 1;
    static final int ANCHORS = 4;

    /** The bits of the flags in the old format that have the place of the distances. */
    private static final int VALUE_OFFSET = 0x3FFF;
    /** Ends a list of distances. */
    private static final int LAST = -1;
    /** Ends a shift across the line. */
    private static final int RESET = -0x8000;
    /** Has to be a power of two. */
    private static final int STACK_SIZE = 8;

    private final AnchorPoints anchors;
    OpenTypeFont font;
    private int format;
    private boolean extended;
    /** If the distances go up instead of to the side. */
    private boolean crossStream;
    /** The last glyphs that got remembered. The new format uses it as a ring. */
    private final int[] stack = new int[STACK_SIZE];
    private int depth;
    /** The glyph that others get attached to, or -1. */
    private int mark;

    KerningMachine(AnchorPoints anchors) {
        this.anchors = anchors;
    }

    /**
     * @param extended If it's a table of <code>kerx</code>.
     */
    void run(int format, StateTable states, boolean extended, boolean crossStream, boolean backwards) {
        this.format = format;
        this.extended = extended;
        this.crossStream = crossStream;
        this.depth = 0;
        Arrays.fill(this.stack, 0);
        this.mark = -1;
        this.run(states, backwards);
    }

    @Override
    void act(int entry, int flags, boolean atEnd) {
        if (this.format == ANCHORS) {
            this.attach(entry, flags, atEnd);
        } else if (this.extended) {
            this.kern(entry, flags);
        } else {
            this.kernOld(flags);
        }
    }

    /**
     * The list has the distances of the remembered glyphs, starting with the newest one. They stay remembered.
     */
    private void kern(int entry, int flags) {
        if ((flags & MARK) != 0) {
            this.stack[this.depth++ % STACK_SIZE] = this.position;
        }
        int index = this.states.table.u16(entry + 4);
        if (index == NOTHING || this.depth == 0) {
            return;
        }
        FontTable table = this.states.table;
        int values = this.states.getArray(16) + index * 2;
        for (int i = this.depth - 1; values < table.length() && this.spend(1); i--) {
            int value = table.s16(values);
            values += 2;
            if (value == LAST) {
                return;
            }
            // The rest of a list that's too long belongs to the first glyph of the text
            this.move(this.stack[i & STACK_SIZE - 1], value);
        }
    }

    /**
     * The same for the old format. The glyphs are forgotten afterwards, and an odd number ends the list.
     */
    private void kernOld(int flags) {
        if ((flags & MARK) != 0) {
            if (this.depth < STACK_SIZE) {
                this.stack[this.depth++] = this.position;
            } else {
                this.depth = 0;
            }
        }
        if ((flags & VALUE_OFFSET) == 0) {
            return;
        }
        int values = this.states.start + (flags & VALUE_OFFSET);
        if (values + this.depth * 2 > this.states.end) {
            this.depth = 0;
        }
        int value = 0;
        while ((value & 1) == 0 && this.depth > 0) {
            value = this.states.table.s16(values);
            values += 2;
            this.move(this.stack[--this.depth], value & ~1);
        }
    }

    private void move(int position, int value) {
        if (position >= this.buffer.length) {
            return;
        }
        int i = this.getIndex(position);
        if (!this.crossStream) {
            int kerning = this.font.scale(value);
            this.buffer.advances[i] += kerning;
            this.buffer.offsetsX[i] += kerning;
        } else if (value == RESET) {
            this.buffer.attachments[i] = 0;
            this.buffer.offsetsY[i] = 0;
        } else if (this.buffer.attachments[i] != 0) {
            // All glyphs behind this one move with it
            this.buffer.offsetsY[i] += this.font.scale(value);
            this.buffer.hasAttachments = true;
        }
    }

    private void attach(int entry, int flags, boolean atEnd) {
        int action = this.states.table.u16(entry + 4);
        if (this.mark >= 0 && action != NOTHING && !atEnd) {
            // The highest byte is the kind of the anchors. Only the ones out of a table of their own exist in fonts
            int points = this.states.start + (this.states.table.i32(this.states.start + 16) & 0xFFFFFF) + action * 4;
            int parent = this.getIndex(this.mark);
            int child = this.getIndex(this.position);
            int parentPoint = this.anchors.find(this.buffer.glyphs[parent], this.states.table.u16(points));
            int childPoint = this.anchors.find(this.buffer.glyphs[child], this.states.table.u16(points + 2));
            this.buffer.offsetsX[child] = this.font.scale(this.anchors.getX(parentPoint)) - this.font.scale(this.anchors.getX(childPoint));
            this.buffer.offsetsY[child] = this.font.scale(this.anchors.getY(parentPoint)) - this.font.scale(this.anchors.getY(childPoint)) + Attachments.getHeight(this.buffer, parent);
            this.buffer.attachments[child] = Attachments.mark(parent - child);
            this.buffer.hasAttachments = true;
        }
        if ((flags & MARK) != 0) {
            this.mark = this.position;
        }
    }

}
