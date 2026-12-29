package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import org.jetbrains.annotations.NotNull;
import java.util.function.IntBinaryOperator;

/**
 * Applies the lookups of <code>GSUB</code> and <code>GPOS</code> to a buffer. {@link #startRun} has to be called for every text before anything else. Not thread-safe.
 */
public final class LookupEngine {

    /** How deep lookups can call each other. */
    static final int MAX_NESTING = 64;
    /** Broken fonts can have lookups that call each other in all combinations. After this many calls per glyph, no more of them get executed. */
    private static final int MAX_CALLS_PER_GLYPH = 1024;
    private static final int MIN_MAX_CALLS = 16384;
    /** The limit for the work inside of lookups, see {@link GlyphMatcher#spend(int)}. The most complex fonts, which are the ones for Urdu, need a fifth of it. */
    private static final long MAX_STEPS_PER_GLYPH = 1L << 13;
    private static final long EXTRA_STEPS = 1L << 20;

    private static final int GSUB_REVERSE = 8;

    private final GlyphBuffer buffer;
    private final GlyphMatcher matcher;
    private final Substitutions substitutions;
    private final Positionings positionings;
    /** All glyphs that are or were in the buffer. */
    private final GlyphDigest digest = new GlyphDigest();
    private OpenTypeFont font;
    private boolean rightToLeft;
    private GlyphDefinitions definitions;
    private LayoutTable layout;
    private int remainingCalls;
    private int depth;

    public LookupEngine(@NotNull GlyphBuffer buffer) {
        this.buffer = buffer;
        this.matcher = new GlyphMatcher(buffer);
        Contexts contexts = new Contexts(this, buffer, this.matcher);
        this.substitutions = new Substitutions(this, buffer, this.matcher, contexts);
        this.positionings = new Positionings(buffer, this.matcher, contexts);
    }

    /**
     * Prepares the engine for the text in the buffer. Has to be called for every text, after all characters got their glyphs and before the first lookup. Otherwise, lookups get skipped by mistake,
     * because the engine doesn't know the new glyphs.<br><br>
     *
     * This also finds out which glyphs are letters, ligatures and marks, and resets the limits for the work that broken fonts can cause.
     *
     * @param rightToLeft If the glyphs in the buffer go from right to left. That's not always the direction of the text, see the docs of the package
     * {@link de.keksuccino.persephone.media.subtitle.shape shape}.
     */
    public void startRun(@NotNull OpenTypeFont font, @NotNull GlyphDefinitions definitions, boolean rightToLeft) {
        this.font = font;
        this.rightToLeft = rightToLeft;
        this.definitions = definitions;
        this.positionings.startRun(font, rightToLeft);
        this.substitutions.resetRandom();
        this.remainingCalls = Math.max(MIN_MAX_CALLS, this.buffer.length * MAX_CALLS_PER_GLYPH);
        this.matcher.startRun(EXTRA_STEPS + this.buffer.length * MAX_STEPS_PER_GLYPH);
        this.depth = 0;
        this.digest.clear();
        boolean guess = !definitions.hasGlyphClasses();
        for (int i = 0; i < this.buffer.length; i++) {
            int glyph = this.buffer.glyphs[i];
            this.digest.add(glyph);
            if (guess) {
                // Invisible characters aren't marks, so that nothing gets attached to them
                boolean mark = this.buffer.getCategory(i) == Character.NON_SPACING_MARK && !this.buffer.isIgnorable(i);
                this.buffer.setGlyphProperties(i, mark ? GlyphBuffer.MARK : GlyphBuffer.BASE);
            } else {
                this.buffer.setGlyphProperties(i, definitions.getProperties(glyph));
            }
        }
    }

    /**
     * Has to be called for every glyph that didn't come out of a lookup, so that the lookups don't miss it.
     */
    public void announceGlyph(int glyph) {
        this.digest.add(glyph);
    }

    /**
     * Applies a lookup to all glyphs. For <code>GPOS</code>, the positions must be there already.
     */
    public void apply(@NotNull LayoutTable layout, @NotNull FeatureMap.Use use) {
        Lookup lookup = layout.getLookup(use.lookup);
        if (lookup == null || !lookup.digest.mayShare(this.digest)) {
            return;
        }
        this.layout = layout;
        this.matcher.start(layout, this.definitions, use);
        this.matcher.setFlags(lookup.flags);
        this.substitutions.start(layout, use);
        this.positionings.start(layout);
        if (!layout.positioning && lookup.type == GSUB_REVERSE) {
            this.applyBackwards(lookup, use.mask);
        } else {
            this.applyForwards(lookup, use.mask);
        }
    }

    /**
     * Changes the distances between all neighbors. Marks don't count.
     *
     * @param pairs Gets the left and the right glyph, and returns how much their distance changes, in units of the font. Negative numbers move them closer together.
     * @param mask The glyphs that it's for have one of these bits.
     * @param backwards If the glyphs in the buffer go from right to left. Pairs always have the order on the screen, so they start at the end of the buffer then.
     */
    public void applyKerning(@NotNull IntBinaryOperator pairs, int mask, boolean backwards) {
        GlyphBuffer buffer = this.buffer;
        this.matcher.startKerning(this.definitions, mask);
        int left = backwards ? buffer.length - 1 : 0;
        while (left >= 0 && left < buffer.length) {
            int right = -1;
            if ((buffer.masks[left] & mask) != 0) {
                right = backwards ? this.matcher.previous(left, false, 0, GlyphMatcher.ANY, 0, 0) : this.matcher.next(left, false, 0, GlyphMatcher.ANY, 0, 0);
            }
            if (right < 0) {
                left += backwards ? -1 : 1;
                continue;
            }
            int kerning = this.font.scale(pairs.applyAsInt(buffer.glyphs[left], buffer.glyphs[right]));
            if (kerning != 0) {
                // Both glyphs share the distance, so that something between them, like the end of an underline, stays in the middle
                int half = kerning >> 1;
                buffer.advances[left] += half;
                buffer.advances[right] += kerning - half;
                buffer.offsetsX[right] += kerning - half;
            }
            left = right;
        }
    }

    private void applyForwards(Lookup lookup, int mask) {
        GlyphBuffer buffer = this.buffer;
        GlyphDigest digest = lookup.digest;
        buffer.startOutput();
        while (true) {
            int next = buffer.index;
            while (next < buffer.length && !(digest.mayContain(buffer.glyphs[next]) && (buffer.masks[next] & mask) != 0 && this.matcher.accepts(next))) {
                next++;
            }
            if (next == buffer.length) {
                break;
            }
            buffer.skipTo(next);
            if (!this.applySubtables(lookup)) {
                buffer.next();
            }
        }
        buffer.finishOutput();
    }

    private void applyBackwards(Lookup lookup, int mask) {
        for (int i = this.buffer.length - 1; i >= 0; i--) {
            int glyph = this.buffer.glyphs[i];
            if (lookup.digest.mayContain(glyph) && (this.buffer.masks[i] & mask) != 0 && this.matcher.accepts(i)) {
                for (int j = 0; j < lookup.subtables.length; j++) {
                    if (lookup.digests[j].mayContain(glyph) && this.substitutions.applyReverse(lookup.subtables[j], i)) {
                        break;
                    }
                }
            }
        }
        this.buffer.index = 0;
    }

    private boolean applySubtables(Lookup lookup) {
        if (!this.matcher.spend(lookup.subtables.length)) {
            return false;
        }
        int glyph = this.buffer.glyphs[this.buffer.index];
        for (int i = 0; i < lookup.subtables.length; i++) {
            if (lookup.digests[i].mayContain(glyph) && (this.layout.positioning ? this.positionings.apply(lookup.type, lookup.subtables[i]) : this.substitutions.apply(lookup.type, lookup.subtables[i]))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Applies another lookup to the next glyph, because a context wants it.
     *
     * @return False if it did nothing.
     */
    boolean applyNested(int lookupIndex) {
        if (this.depth == MAX_NESTING || this.remainingCalls <= 0) {
            return false;
        }
        this.remainingCalls--;
        Lookup lookup = this.layout.getLookup(lookupIndex);
        if (lookup == null) {
            return false;
        }
        int flags = this.matcher.getFlags();
        this.matcher.setFlags(lookup.flags);
        this.depth++;
        boolean applied = this.applySubtables(lookup);
        this.depth--;
        this.matcher.setFlags(flags);
        return applied;
    }

    /**
     * How many lookups are being applied inside of each other, 0 for the outermost one.
     */
    int getDepth() {
        return this.depth;
    }

    boolean hasRemainingCalls() {
        return this.remainingCalls > 0;
    }

    /**
     * Replaces a glyph in the buffer.
     *
     * @param guessedClass The class for fonts that don't define one, or 0 if it stays the same.
     * @param history {@link GlyphBuffer#LIGATED}, {@link GlyphBuffer#MULTIPLIED} or 0.
     */
    void setGlyph(int i, int glyph, int guessedClass, int history) {
        int properties = this.buffer.properties[i] & 0xFFFF | GlyphBuffer.SUBSTITUTED | history;
        if (history == GlyphBuffer.LIGATED) {
            // Only the last one of both counts
            properties &= ~GlyphBuffer.MULTIPLIED;
        }
        int kept = properties & (GlyphBuffer.SUBSTITUTED | GlyphBuffer.LIGATED | GlyphBuffer.MULTIPLIED);
        if (this.definitions.hasGlyphClasses()) {
            properties = kept | this.definitions.getProperties(glyph);
        } else if (guessedClass != 0) {
            properties = kept | guessedClass;
        }
        this.buffer.setGlyphProperties(i, properties);
        this.buffer.glyphs[i] = glyph;
        this.digest.add(glyph);
    }

}
