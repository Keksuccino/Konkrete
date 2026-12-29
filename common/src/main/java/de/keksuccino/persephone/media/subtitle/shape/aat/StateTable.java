package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphDigest;
import java.util.Arrays;

/**
 * A state table: has an entry for every state and every class of glyphs, with the next state, some flags, and what to do. The <code>kern</code> table uses an old format of it with smaller numbers.
 */
final class StateTable {

    /** The classes that exist in all tables. */
    static final int END_OF_TEXT = 0;
    /** Glyphs that the table doesn't have a class for. */
    private static final int OUT_OF_BOUNDS = 1;
    /** {@link GlyphBuffer#DELETED_GLYPH}. */
    private static final int DELETED = 2;

    /** Good fonts have less. Broken ones would fill the memory otherwise. */
    private static final int MAX_KEPT_LOOKUPS = 256;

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
    /** The lookup tables that were needed already. */
    private LookupTable[] lookups = new LookupTable[0];
    /** The glyphs at which the table does something in the first state. All others can be skipped there. Can also contain glyphs that don't belong to it, like every digest. */
    final GlyphDigest starters = new GlyphDigest();
    /** If the table also does something in the first state at glyphs that it doesn't have a class for. Then no glyph can be skipped. */
    final boolean startsAnywhere;
    /** If the table also does something in the first state at the end of the text. */
    private final boolean startsAtEnd;

    /**
     * @param entrySize In bytes.
     * @param actionCount How many numbers an entry has that say what to do. They are behind the flags, and 0xFFFF means nothing.
     * @param actionFlags An entry only does something if it has one of these flags. 0 if it doesn't need any.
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
        this.classes.collectGlyphs(this.starters, this.end, this::isStart);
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
     * If it's worth going through a text with this table. False if the table could start at unknown glyphs or at the end of the text, but the text has no glyph with a class that does something in the
     * first state.<br><br>
     *
     * For all other tables, it's always true, even if they have nothing to do. Checking them isn't worth it, because {@link StateMachine#run(StateTable, boolean)} skips all glyphs that aren't in
     * {@link #starters} very fast.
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
        if (index < this.lookups.length && this.lookups[index] != null) {
            return this.lookups[index];
        }
        int offsets = this.getArray(16);
        LookupTable lookup = new LookupTable(this.table, offsets + this.table.i32(offsets + index * 4), 2);
        if (index < MAX_KEPT_LOOKUPS) {
            if (index >= this.lookups.length) {
                this.lookups = Arrays.copyOf(this.lookups, index + 1);
            }
            this.lookups[index] = lookup;
        }
        return lookup;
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
