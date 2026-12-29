package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;

/**
 * Walks through the glyphs of a text and does what a {@link StateTable} says. The meaning of the entries depends on the kind of table, so every kind has a subclass.
 */
abstract class StateMachine {

    /** Flags that all kinds of entries have. The first one remembers the current glyph for a later entry, the second one looks at the same glyph again in the next state. */
    static final int MARK = 0x8000;
    private static final int STAY = 0x4000;
    /** Stands for an entry that has nothing to do. */
    static final int NOTHING = 0xFFFF;

    /** Broken tables can stay at a glyph forever, so that's only possible this often. */
    private static final int MAX_REPEATS_PER_GLYPH = 64;
    private static final int MIN_MAX_REPEATS = 16384;
    /** The limit for all work together, see {@link #spend(int)}. Good fonts need about 100 steps per glyph. */
    private static final int MAX_STEPS_PER_GLYPH = 1 << 12;
    private static final int EXTRA_STEPS = 1 << 20;

    GlyphBuffer buffer;
    StateTable states;
    /** If the machine starts at the last glyph of the buffer. */
    private boolean backwards;
    /** The number of glyphs that the machine already has behind it, which is the place of the current one if it doesn't go backwards. */
    int position;
    private int remainingRepeats;
    private long remainingSteps;

    /**
     * Sets the text for the next tables, and starts counting the work again. Has to be called before the first table of every text.
     */
    final void startText(GlyphBuffer buffer) {
        this.buffer = buffer;
        this.remainingRepeats = Math.max(MIN_MAX_REPEATS, buffer.length * MAX_REPEATS_PER_GLYPH);
        this.remainingSteps = EXTRA_STEPS + (long) buffer.length * MAX_STEPS_PER_GLYPH;
    }

    /**
     * Counts the work. Tables of broken fonts can be endless.
     *
     * @return False if it's too much.
     */
    final boolean spend(int steps) {
        this.remainingSteps -= steps;
        return this.remainingSteps > 0L;
    }

    /**
     * Counts the work of an operation that can go through the whole buffer, like merging clusters. A glyph counts much less here than a step through the states, because such loops are fast. If it's
     * too much, the next call of {@link #spend(int)} returns false.
     */
    final void spendForText() {
        this.remainingSteps -= 1 + (this.buffer.length >> 4);
    }

    /**
     * Goes through the text with one table, until the end or until it was too much work.
     *
     * @param backwards If it starts at the last glyph of the buffer.
     */
    final void run(StateTable states, boolean backwards) {
        if (!states.canStart(this.buffer)) {
            return;
        }
        this.states = states;
        this.backwards = backwards;
        this.position = 0;
        int state = 0;
        while (this.spend(1)) {
            // The end of the text counts as one more glyph. The buffer can grow at every step
            boolean atEnd = this.position == this.buffer.length;
            int glyph = atEnd ? 0 : this.buffer.glyphs[this.getIndex(this.position)];
            if (state == 0 && !atEnd && !states.startsAnywhere && !states.starters.mayContain(glyph)) {
                this.position++;
                continue;
            }
            int entry = states.getEntry(state, atEnd ? StateTable.END_OF_TEXT : states.getClass(glyph));
            int flags = states.getFlags(entry);
            this.act(entry, flags, atEnd);
            if (atEnd && this.position == this.buffer.length) {
                return;
            }
            state = states.getNextState(entry);
            if (!stays(flags) || this.remainingRepeats-- <= 0) {
                this.position++;
            }
        }
    }

    static boolean stays(int flags) {
        return (flags & STAY) != 0;
    }

    /**
     * Where a glyph is in the buffer.
     */
    final int getIndex(int position) {
        return this.backwards ? this.buffer.length - 1 - position : position;
    }

    /**
     * Does what an entry says.
     *
     * @param entry Where it is in the table.
     * @param atEnd If there is no current glyph.
     */
    abstract void act(int entry, int flags, boolean atEnd);

}
