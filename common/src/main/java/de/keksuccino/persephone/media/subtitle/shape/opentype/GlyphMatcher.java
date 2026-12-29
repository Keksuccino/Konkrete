package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;

/**
 * Finds the neighbors of a glyph like a lookup sees them: without the glyphs that its flags ignore, and without invisible characters.
 */
final class GlyphMatcher {

    /** How a value describes a glyph: every glyph fits, it's the glyph itself, a class out of a class definition, or the offset of a coverage table. See {@link GlyphSets} for the last two. */
    static final int ANY = 0;
    static final int GLYPH = 1;
    static final int CLASS = 2;
    static final int COVERAGE = 3;

    /** Results of {@link #peek(int)}. */
    static final int NOTHING = -1;
    static final int UNSURE = -2;

    private final GlyphBuffer buffer;
    private FontTable table;
    private GlyphDefinitions definitions;
    private boolean positioning;
    /** See {@link Lookup#flags}. */
    private int flags;
    private int mask;
    private boolean skipNonJoiners;
    private boolean skipJoiners;
    private boolean perSyllable;
    /** See {@link #spend(int)}. */
    private long remainingSteps;

    GlyphMatcher(GlyphBuffer buffer) {
        this.buffer = buffer;
    }

    /**
     * Prepares it for a new run.
     *
     * @param steps How much work it may do for the run.
     */
    void startRun(long steps) {
        this.remainingSteps = steps;
    }

    /**
     * Counts the glyphs and rules that lookups look at. Broken fonts can have millions of rules, and then everything stops matching after some time.
     *
     * @return False if there was too much work already.
     */
    boolean spend(int steps) {
        this.remainingSteps -= steps;
        return this.remainingSteps > 0L;
    }

    /**
     * Prepares it for a lookup that a feature uses.
     */
    void start(LayoutTable layout, GlyphDefinitions definitions, FeatureMap.Use use) {
        this.table = layout.table;
        this.definitions = definitions;
        this.positioning = layout.positioning;
        this.mask = use.mask;
        this.skipNonJoiners = use.skipNonJoiners;
        this.skipJoiners = use.skipJoiners;
        this.perSyllable = use.perSyllable && !layout.positioning;
    }

    /**
     * Prepares it for a <code>kern</code> table, which ignores marks.
     */
    void startKerning(GlyphDefinitions definitions, int mask) {
        this.definitions = definitions;
        this.positioning = true;
        this.skipJoiners = true;
        this.mask = mask;
        this.perSyllable = false;
        this.flags = GlyphBuffer.MARK;
    }

    void setFlags(int flags) {
        this.flags = flags;
    }

    int getFlags() {
        return this.flags;
    }

    /**
     * If the lookup doesn't ignore a glyph.
     */
    boolean accepts(int i) {
        return this.accepts(i, this.flags);
    }

    private boolean accepts(int i, int flags) {
        int properties = this.buffer.properties[i];
        if ((properties & flags & Lookup.IGNORED_CLASSES) != 0) {
            return false;
        }
        if ((properties & GlyphBuffer.MARK) != 0) {
            if ((flags & Lookup.USE_MARK_SET) != 0) {
                return this.definitions.isInMarkSet(flags >>> 16, this.buffer.glyphs[i]);
            }
            if ((flags & Lookup.MARK_CLASS) != 0) {
                return (flags & Lookup.MARK_CLASS) == (properties & GlyphBuffer.MARK_CLASS_MASK);
            }
        }
        return true;
    }

    /**
     * If a lookup may look through a character, because it's invisible. Joiners are special: they are there to prevent something, or to cause it.
     *
     * @param context If the glyph is in front of or behind the ones that get changed.
     */
    private boolean isSkippable(int i, boolean context) {
        if (!this.buffer.isIgnorable(i) || this.buffer.glyphs[i] == GlyphBuffer.DELETED_GLYPH) {
            return false;
        }
        if (this.buffer.isJoiner(i)) {
            return context || this.skipJoiners;
        }
        // Everything else can only prevent substitutions
        return this.positioning || !this.buffer.isHidden(i) && (!this.buffer.isNonJoiner(i) || context && this.skipNonJoiners);
    }

    boolean matches(int i, int mode, int classes, int value) {
        int glyph = this.buffer.glyphs[i];
        return switch (mode) {
            case GLYPH -> glyph == value;
            case CLASS -> GlyphSets.getClass(this.table, classes, glyph) == value;
            default -> GlyphSets.getCoverageIndex(this.table, value, glyph) >= 0;
        };
    }

    /**
     * Finds the next glyph that isn't ignored, if it fits.
     *
     * @param i The search starts behind this glyph.
     * @param context If the glyph is only a condition in front of or behind the ones that get changed. Then it doesn't need the mask of the feature, and other rules decide which joiners get skipped,
     * see {@link FeatureMap#MANUAL_JOINERS}.
     * @param syllable The syllable that it has to be in, or 0.
     * @param mode What the value is: {@link #ANY}, {@link #GLYPH}, {@link #CLASS} or {@link #COVERAGE}.
     * @param classes The class definition, only for {@link #CLASS}.
     * @return Its index, or -1 if there is none, if it doesn't fit, or if there was too much work already.
     */
    int next(int i, boolean context, int syllable, int mode, int classes, int value) {
        while (++i < this.buffer.length && this.spend(1)) {
            if (!this.accepts(i)) {
                continue;
            }
            boolean skippable = this.isSkippable(i, context);
            if (this.isPossible(i, context, syllable) && ((mode == ANY) ? !skippable : this.matches(i, mode, classes, value))) {
                return i;
            }
            if (!skippable) {
                return -1;
            }
        }
        return -1;
    }

    /**
     * Finds the next glyph that a lookup sees behind another one, without comparing it with anything. It has to be the second glyph of every sequence that matches there, so all rules with another
     * second glyph can be skipped.
     *
     * @return Its index, {@link #NOTHING} if there can't be a second one, or {@link #UNSURE} if it's invisible, so that some sequences could look through it and others not.
     */
    int peek(int i) {
        int syllable = this.getSyllableLimit(i);
        while (++i < this.buffer.length && this.spend(1)) {
            if (this.accepts(i)) {
                return this.isSkippable(i, false) ? UNSURE : this.isPossible(i, false, syllable) ? i : NOTHING;
            }
        }
        return NOTHING;
    }

    /**
     * Finds the glyph in front of another one that isn't ignored, if it fits. Goes through the glyphs that are done.
     *
     * @param i The search starts in front of this glyph.
     * @param context If the glyph is only a condition in front of or behind the ones that get changed. Then it doesn't need the mask of the feature, and other rules decide which joiners get skipped,
     * see {@link FeatureMap#MANUAL_JOINERS}.
     * @param syllable The syllable that it has to be in, or 0.
     * @param mode What the value is: {@link #ANY}, {@link #GLYPH}, {@link #CLASS} or {@link #COVERAGE}.
     * @param classes The class definition, only for {@link #CLASS}.
     * @return Its index, or -1 if there is none, if it doesn't fit, or if there was too much work already.
     */
    int previous(int i, boolean context, int syllable, int mode, int classes, int value) {
        while (--i >= 0 && this.spend(1)) {
            if (!this.accepts(i)) {
                continue;
            }
            boolean skippable = this.isSkippable(i, context);
            if (this.isPossible(i, context, syllable) && ((mode == ANY) ? !skippable : this.matches(i, mode, classes, value))) {
                return i;
            }
            if (!skippable) {
                return -1;
            }
        }
        return -1;
    }

    private boolean isPossible(int i, boolean context, int syllable) {
        return (context || (this.buffer.masks[i] & this.mask) != 0) && (syllable == 0 || this.buffer.getSyllable(i) == syllable);
    }

    /**
     * Finds the glyph in front of another one, but only looks at certain classes instead of the flags of the lookup. Only for positioning.
     *
     * @param flags What it ignores, with the bits of {@link Lookup#flags}.
     */
    int previousWithFlags(int i, int flags) {
        while (--i >= 0 && this.spend(1)) {
            if (this.accepts(i, flags) && !this.isSkippable(i, false)) {
                return ((this.buffer.masks[i] & this.mask) != 0) ? i : -1;
            }
        }
        return -1;
    }

    /**
     * The syllable that lookups must not leave, or 0 if they may.
     */
    int getSyllableLimit(int i) {
        return this.perSyllable ? this.buffer.getSyllable(i) : 0;
    }

}
