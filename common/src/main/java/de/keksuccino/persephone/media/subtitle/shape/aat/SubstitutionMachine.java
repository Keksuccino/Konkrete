package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphDigest;

/**
 * The state tables of <code>morx</code>, which replace, move, remove and add glyphs.
 */
final class SubstitutionMachine extends StateMachine {

    /** Types of subtables. */
    static final int REARRANGEMENT = 0;
    static final int CONTEXTUAL = 1;
    static final int LIGATURE = 2;
    static final int INSERTION = 5;

    /** Flags of entries. */
    private static final int MARK_LAST = 0x2000;
    private static final int PERFORM_ACTION = 0x2000;
    private static final int INSERT_BEFORE_CURRENT = 0x0800;
    private static final int INSERT_BEFORE_MARKED = 0x0400;

    /** Bits of a ligature action. */
    private static final int LAST = 0x80000000;
    private static final int STORE = 0x40000000;

    /** The longest part of a text that gets rearranged. */
    private static final int MAX_RANGE = 64;
    /** For every verb, how many glyphs move from the start to the end (upper half), and from the end to the start. 3 stands for two glyphs that also change places with each other. */
    private static final int[] VERBS = {0x00, 0x10, 0x01, 0x11, 0x20, 0x30, 0x02, 0x03, 0x12, 0x13, 0x21, 0x31, 0x22, 0x32, 0x23, 0x33};

    private static final int MAX_COMPONENTS = 64;

    /** All glyphs that are or were in the text. */
    final GlyphDigest digest = new GlyphDigest();
    private int type;
    /** The remembered glyph, or the start of the part to rearrange. */
    private int mark;
    private boolean hasMark;
    private int rangeEnd;
    /** The places of the glyphs that can become a ligature. It's a ring, so very long ones lose their first parts. */
    private final int[] components = new int[MAX_COMPONENTS];
    private int componentCount;

    void run(int type, StateTable states) {
        this.type = type;
        this.mark = 0;
        this.hasMark = false;
        this.rangeEnd = 0;
        this.componentCount = 0;
        this.run(states, false);
    }

    void setGlyph(int i, int glyph) {
        this.buffer.glyphs[i] = glyph;
        this.digest.add(glyph);
    }

    private void mergeClusters(int start, int end) {
        // It can touch all glyphs, but that's much faster than going through the states
        this.spend(this.buffer.length >> 4);
        this.buffer.mergeClusters(start, end);
    }

    @Override
    void act(int entry, int flags, boolean atEnd) {
        switch (this.type) {
            case REARRANGEMENT -> this.rearrange(flags);
            case CONTEXTUAL -> this.replace(entry, flags, atEnd);
            case LIGATURE -> this.combine(entry, flags, atEnd);
            default -> this.insert(entry, flags);
        }
    }

    private void rearrange(int flags) {
        GlyphBuffer buffer = this.buffer;
        int next = Math.min(this.position + 1, buffer.length);
        if ((flags & MARK) != 0) {
            this.mark = this.position;
        }
        if ((flags & MARK_LAST) != 0) {
            this.rangeEnd = next;
        }
        int verb = VERBS[flags & 0x0F];
        int left = Math.min(2, verb >> 4);
        int right = Math.min(2, verb & 0x0F);
        int start = this.mark;
        int end = this.rangeEnd;
        if (verb == 0 || end - start < left + right || end - start > MAX_RANGE) {
            return;
        }
        // Clusters in front of the index don't get changed
        buffer.index = this.position;
        this.mergeClusters(start, next);
        this.mergeClusters(start, end);
        buffer.index = 0;
        // Turning everything around already swaps both sides
        buffer.reverse(start, end);
        buffer.reverse(start + right, end - left);
        if (verb >> 4 == 2) {
            buffer.reverse(end - 2, end);
        }
        if ((verb & 0x0F) == 2) {
            buffer.reverse(start, start + 2);
        }
    }

    private void replace(int entry, int flags, boolean atEnd) {
        if (atEnd && !this.hasMark) {
            return;
        }
        this.replace(this.mark, this.states.table.u16(entry + 4));
        this.replace(Math.min(this.position, this.buffer.length - 1), this.states.table.u16(entry + 6));
        if ((flags & MARK) != 0) {
            this.hasMark = true;
            this.mark = this.position;
        }
    }

    private void replace(int i, int lookup) {
        if (lookup != NOTHING) {
            int glyph = this.states.getLookup(lookup).get(this.buffer.glyphs[i], -1);
            if (glyph >= 0) {
                this.setGlyph(i, glyph);
            }
        }
    }

    private void combine(int entry, int flags, boolean atEnd) {
        if ((flags & MARK) != 0) {
            // Entries that stay at a glyph must not add it twice
            if (this.componentCount > 0 && this.components[(this.componentCount - 1) % MAX_COMPONENTS] == this.position) {
                this.componentCount--;
            }
            this.components[this.componentCount++ % MAX_COMPONENTS] = this.position;
        }
        if ((flags & PERFORM_ACTION) == 0 || this.componentCount == 0 || atEnd) {
            return;
        }
        FontTable table = this.states.table;
        int action = this.states.getArray(16) + table.u16(entry + 4) * 4;
        int componentTable = this.states.getArray(20);
        int ligatures = this.states.getArray(24);
        int ligature = 0;
        int cursor = this.componentCount;
        int value;
        do {
            if (cursor == 0) {
                // The font wants more glyphs than there are
                this.componentCount = 0;
                return;
            }
            int i = this.components[--cursor % MAX_COMPONENTS];
            value = table.i32(action);
            action += 4;
            // The lowest 30 bits are a signed number
            int component = componentTable + (this.buffer.glyphs[i] + (value << 2 >> 2)) * 2;
            if (component < componentTable || component >= table.length()) {
                return;
            }
            ligature += table.u16(component);
            if ((value & (LAST | STORE)) != 0) {
                this.setGlyph(i, table.u16(ligatures + ligature * 2));
                int end = this.components[(this.componentCount - 1) % MAX_COMPONENTS] + 1;
                while (this.componentCount - 1 > cursor) {
                    this.setGlyph(this.components[--this.componentCount % MAX_COMPONENTS], GlyphBuffer.DELETED_GLYPH);
                }
                this.mergeClusters(i, end);
            }
        } while ((value & LAST) == 0);
    }

    private void insert(int entry, int flags) {
        int previousMark = this.mark;
        if ((flags & MARK) != 0) {
            this.mark = this.position;
        }
        this.position += this.insert(previousMark, this.states.table.u16(entry + 6), flags & 0x1F, (flags & INSERT_BEFORE_MARKED) != 0);
        int count = this.insert(this.position, this.states.table.u16(entry + 4), flags >> 5 & 0x1F, (flags & INSERT_BEFORE_CURRENT) != 0);
        if (!stays(flags)) {
            this.position += count;
        }
    }

    /**
     * Adds glyphs next to another one. They get everything else from it.
     *
     * @param index The place of the first one in the list of the table.
     * @return How many glyphs got added.
     */
    private int insert(int i, int index, int count, boolean before) {
        GlyphBuffer buffer = this.buffer;
        if (index == NOTHING || count == 0 || buffer.length == 0) {
            return 0;
        }
        this.spend(buffer.length);
        int source = Math.min(i, buffer.length - 1);
        int original = buffer.glyphs[source];
        int target = (before || i > source) ? i : i + 1;
        int added = buffer.repeat(source, count);
        buffer.glyphs[(target > source) ? source : source + added] = original;
        int glyphs = this.states.getArray(16) + index * 2;
        for (int j = 0; j < added; j++) {
            this.setGlyph(target + j, this.states.table.u16(glyphs + j * 2));
        }
        return added;
    }

}
