package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphDigest;

/**
 * A state table: has an entry for every state and every class of glyphs, with the next state, some flags, and what to do. The <code>kern</code> table uses an old format of it with smaller numbers.
 */
final class StateTable {

    /** The classes that exist in all tables. */
    static final int END_OF_TEXT = 0;
    private static final int OUT_OF_BOUNDS = 1;
    private static final int DELETED = 2;

    final FontTable table;
    /** Where the header starts. All offsets count from here. */
    final int start;
    /** The end of the subtable. */
    final int end;
    private final boolean extended;
    private final int classCount;
    private final LookupTable classes;
    private final int states;
    private final int entries;
    private final int entrySize;
    private final int actionCount;
    private final int actionFlags;
    /** The glyphs at which something can happen in the first state. */
    final GlyphDigest starters = new GlyphDigest();
    /** If something also happens there at glyphs that don't have a class. */
    final boolean startsAnywhere;
    private final boolean startsAtEnd;

    /**
     * @param entrySize In bytes.
     * @param actionCount How many numbers an entry has that say what to do. They are behind the flags, and 0xFFFF means nothing.
     */
    StateTable(FontTable table, int start, int end, boolean extended, int entrySize, int actionCount, int actionFlags) {
        this.table = table;
        this.start = start;
        this.end = Math.min(end, table.length());
        this.extended = extended;
        this.entrySize = entrySize;
        this.actionCount = actionCount;
        this.actionFlags = actionFlags;
        this.classCount = extended ? table.i32(start) : table.u16(start);
        this.classes = extended ? new LookupTable(table, start + table.i32(start + 4), 2) : new LookupTable(table, start + table.u16(start + 2));
        this.states = start + (extended ? table.i32(start + 8) : table.u16(start + 4));
        this.entries = start + (extended ? table.i32(start + 12) : table.u16(start + 6));
        this.classes.collectGlyphs(this.starters, this::isStart);
        if (this.isStart(DELETED)) {
            this.starters.add(GlyphBuffer.DELETED_GLYPH);
        }
        this.startsAnywhere = this.isStart(OUT_OF_BOUNDS);
        this.startsAtEnd = this.isStart(END_OF_TEXT);
    }

    /**
     * If anything happens at a class in the first state.
     */
    private boolean isStart(int glyphClass) {
        int entry = this.getEntry(0, glyphClass);
        int flags = this.getFlags(entry);
        if (this.getNextState(entry) != 0 || (flags & StateMachine.MARK) != 0) {
            return true;
        }
        boolean active = this.actionCount == 0;
        for (int i = 0; i < this.actionCount; i++) {
            active |= this.table.u16(entry + 4 + i * 2) != StateMachine.NOTHING;
        }
        return active && (this.actionFlags == 0 || (flags & this.actionFlags) != 0);
    }

    /**
     * If the table has something to do for a text. Even if it could start at unknown glyphs or at the end, it needs at least one glyph that it knows.
     */
    boolean canStart(GlyphBuffer buffer) {
        if (!this.startsAnywhere && !this.startsAtEnd) {
            return true;
        }
        for (int i = 0; i < buffer.length; i++) {
            int glyph = buffer.glyphs[i];
            int glyphClass = (glyph == GlyphBuffer.DELETED_GLYPH) ? DELETED : this.classes.get(glyph, -1);
            if (glyphClass >= 0 && this.isStart(glyphClass)) {
                return true;
            }
        }
        return false;
    }

    int getClass(int glyph) {
        return (glyph == GlyphBuffer.DELETED_GLYPH) ? DELETED : this.classes.get(glyph, OUT_OF_BOUNDS);
    }

    /**
     * @param header The place in the header that has the offset.
     * @return Where one of the arrays behind the states starts.
     */
    int getArray(int header) {
        return this.start + this.table.i32(this.start + header);
    }

    /**
     * The tables with replacements that contextual entries point to.
     */
    LookupTable getLookup(int index) {
        int lookups = this.getArray(16);
        return new LookupTable(this.table, lookups + this.table.i32(lookups + index * 4), 2);
    }

    /**
     * @return Where the entry is in the table.
     */
    int getEntry(int state, int glyphClass) {
        int index = state * this.classCount + ((glyphClass < this.classCount) ? glyphClass : OUT_OF_BOUNDS);
        return this.entries + (this.extended ? this.table.u16(this.states + index * 2) : this.table.u8(this.states + index)) * this.entrySize;
    }

    int getNextState(int entry) {
        int state = this.table.u16(entry);
        // The old format has the offset of the state
        return this.extended ? state : (this.start + state - this.states) / Math.max(1, this.classCount);
    }

    int getFlags(int entry) {
        return this.table.u16(entry + 2);
    }

}
