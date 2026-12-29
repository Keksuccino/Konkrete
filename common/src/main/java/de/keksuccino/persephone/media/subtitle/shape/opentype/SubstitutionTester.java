package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;

/**
 * Finds out if a lookup of <code>GSUB</code> has a rule for exactly a certain sequence of glyphs, without changing anything. The shapers for some scripts have to know what the font can do before they
 * decide about the order of the glyphs.
 */
final class SubstitutionTester {

    /** Good fonts have much less rules for the same first glyph. */
    private static final int MAX_RULES = 4096;

    private final FontTable table;
    private final int[] glyphs;
    private final int count;
    private final boolean withoutContext;
    private int remainingRules = MAX_RULES;

    /**
     * @param count How many glyphs of the array count.
     * @param withoutContext If rules that also need glyphs in front of the sequence or behind it don't count.
     */
    SubstitutionTester(FontTable table, int[] glyphs, int count, boolean withoutContext) {
        this.table = table;
        this.glyphs = glyphs;
        this.count = count;
        this.withoutContext = withoutContext;
    }

    boolean matches(Lookup lookup) {
        for (int i = 0; i < lookup.subtables.length && this.remainingRules-- > 0; i++) {
            if (lookup.digests[i].mayContain(this.glyphs[0]) && this.matches(lookup.type, lookup.subtables[i])) {
                return true;
            }
        }
        return false;
    }

    private boolean matches(int type, int subtable) {
        return switch (type) {
            case 1, 2, 3, 8 -> this.count == 1 && this.getFirstIndex(subtable) >= 0;
            case 4 -> this.matchesLigature(subtable);
            case 5 -> this.matchesContext(subtable);
            case 6 -> this.matchesChainedContext(subtable);
            default -> false;
        };
    }

    private int resolve(int base, int position) {
        return GlyphSets.resolve(this.table, base, position);
    }

    private int getFirstIndex(int subtable) {
        return GlyphSets.getCoverageIndex(this.table, this.resolve(subtable, subtable + 2), this.glyphs[0]);
    }

    private boolean matchesLigature(int subtable) {
        int index = this.getFirstIndex(subtable);
        int set = (index < 0 || index >= this.table.u16(subtable + 4)) ? 0 : this.resolve(subtable, subtable + 6 + index * 2);
        int ligatureCount = (set == 0) ? 0 : this.table.u16(set);
        for (int i = 0; i < ligatureCount && this.remainingRules-- > 0; i++) {
            int ligature = this.resolve(set, set + 2 + i * 2);
            if (ligature != 0 && this.table.u16(ligature + 2) == this.count && this.matchesInput(GlyphMatcher.GLYPH, 0, ligature + 4, 0)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Compares all glyphs behind the first one.
     *
     * @param values 16 bits for each of them, see {@link GlyphMatcher}.
     */
    private boolean matchesInput(int mode, int classes, int values, int base) {
        for (int i = 1; i < this.count; i++) {
            int position = values + (i - 1) * 2;
            boolean matches = switch (mode) {
                case GlyphMatcher.GLYPH -> this.table.u16(position) == this.glyphs[i];
                case GlyphMatcher.CLASS -> this.table.u16(position) == GlyphSets.getClass(this.table, classes, this.glyphs[i]);
                default -> GlyphSets.getCoverageIndex(this.table, this.resolve(base, position), this.glyphs[i]) >= 0;
            };
            if (!matches) {
                return false;
            }
        }
        return true;
    }

    private boolean matchesContext(int subtable) {
        switch (this.table.u16(subtable)) {
            case 1 -> {
                int index = this.getFirstIndex(subtable);
                return index >= 0 && index < this.table.u16(subtable + 4) && this.matchesRules(this.resolve(subtable, subtable + 6 + index * 2), GlyphMatcher.GLYPH, 0);
            }
            case 2 -> {
                int classes = this.resolve(subtable, subtable + 4);
                int index = GlyphSets.getClass(this.table, classes, this.glyphs[0]);
                return this.getFirstIndex(subtable) >= 0 && index < this.table.u16(subtable + 6) && this.matchesRules(this.resolve(subtable, subtable + 8 + index * 2), GlyphMatcher.CLASS, classes);
            }
            case 3 -> {
                return this.table.u16(subtable + 2) == this.count && GlyphSets.getCoverageIndex(this.table, this.resolve(subtable, subtable + 6), this.glyphs[0]) >= 0 && this.matchesInput(GlyphMatcher.COVERAGE, 0, subtable + 8, subtable);
            }
            default -> {
                return false;
            }
        }
    }

    private boolean matchesRules(int set, int mode, int classes) {
        int ruleCount = (set == 0) ? 0 : this.table.u16(set);
        for (int i = 0; i < ruleCount && this.remainingRules-- > 0; i++) {
            int rule = this.resolve(set, set + 2 + i * 2);
            if (rule != 0 && this.table.u16(rule) == this.count && this.matchesInput(mode, classes, rule + 4, 0)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesChainedContext(int subtable) {
        switch (this.table.u16(subtable)) {
            case 1 -> {
                int index = this.getFirstIndex(subtable);
                return index >= 0 && index < this.table.u16(subtable + 4) && this.matchesChainedRules(this.resolve(subtable, subtable + 6 + index * 2), GlyphMatcher.GLYPH, 0);
            }
            case 2 -> {
                int classes = this.resolve(subtable, subtable + 6);
                int index = GlyphSets.getClass(this.table, classes, this.glyphs[0]);
                return this.getFirstIndex(subtable) >= 0 && index < this.table.u16(subtable + 10) && this.matchesChainedRules(this.resolve(subtable, subtable + 12 + index * 2), GlyphMatcher.CLASS, classes);
            }
            case 3 -> {
                int input = subtable + 4 + this.table.u16(subtable + 2) * 2;
                int inputCount = this.table.u16(input);
                return inputCount == this.count && this.isContextAllowed(subtable + 2, input + 2 + inputCount * 2) && GlyphSets.getCoverageIndex(this.table, this.resolve(subtable, input + 2), this.glyphs[0]) >= 0 && this.matchesInput(GlyphMatcher.COVERAGE, 0, input + 4, subtable);
            }
            default -> {
                return false;
            }
        }
    }

    private boolean matchesChainedRules(int set, int mode, int classes) {
        int ruleCount = (set == 0) ? 0 : this.table.u16(set);
        for (int i = 0; i < ruleCount && this.remainingRules-- > 0; i++) {
            int rule = this.resolve(set, set + 2 + i * 2);
            if (rule == 0) {
                continue;
            }
            int input = rule + 2 + this.table.u16(rule) * 2;
            int inputCount = this.table.u16(input);
            if (inputCount == this.count && this.isContextAllowed(rule, input + 2 + (inputCount - 1) * 2) && this.matchesInput(mode, classes, input + 2, 0)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param backtrack Where the number of glyphs in front of the sequence is.
     * @param lookahead The same for the ones behind it.
     */
    private boolean isContextAllowed(int backtrack, int lookahead) {
        return !this.withoutContext || this.table.u16(backtrack) == 0 && this.table.u16(lookahead) == 0;
    }

}
