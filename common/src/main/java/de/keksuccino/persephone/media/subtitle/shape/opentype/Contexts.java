package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;

/**
 * Lookups that call other lookups when a sequence of glyphs matches, for example to replace a letter only in front of a certain other one. There are two types, which look the same in
 * <code>GSUB</code> and <code>GPOS</code>:
 * <ul>
 *     <li>Contextual: a rule is a sequence of glyphs, which is called the input, and a list of lookups that get applied to some of them.</li>
 *     <li>Chained contextual: the rule can also have glyphs that have to be in front of the input (backtrack) and behind it (lookahead). They don't get changed.</li>
 * </ul>
 *
 * Both have three formats. Format 1 lists glyphs, format 2 lists classes of glyphs, and both have a set of rules for every first glyph or class. Format 3 is a single rule with coverage tables.
 */
final class Contexts {

    /** Longer sequences never match. */
    static final int MAX_LENGTH = 64;

    /** Results of {@link #peekSecond(int, int)}. */
    private static final int NO_SECOND = -1;
    private static final int UNKNOWN_SECOND = -2;

    private final LookupEngine engine;
    private final GlyphBuffer buffer;
    private final GlyphMatcher matcher;
    /** The places of the matched glyphs, for every nesting level. */
    private final int[][] positions = new int[LookupEngine.MAX_NESTING + 1][];
    private FontTable table;

    Contexts(LookupEngine engine, GlyphBuffer buffer, GlyphMatcher matcher) {
        this.engine = engine;
        this.buffer = buffer;
        this.matcher = matcher;
    }

    /**
     * Sets the table that has the next subtables. Has to be called before {@link #apply(int)} and {@link #applyChained(int)}.
     */
    void setTable(FontTable table) {
        this.table = table;
    }

    /**
     * An array for the places of matched glyphs that nobody else uses until the current lookup is done.
     */
    int[] getPositions() {
        int depth = this.engine.getDepth();
        int[] result = this.positions[depth];
        if (result == null) {
            // One more than the longest sequence, because nested lookups can make it longer
            result = new int[MAX_LENGTH + 1];
            this.positions[depth] = result;
        }
        return result;
    }

    /**
     * Applies the first rule of a contextual subtable that matches at the next glyph of the buffer, and moves the buffer behind the input.
     *
     * @param subtable Where the subtable starts.
     * @return False if no rule matches. Then nothing changed. True doesn't mean that the lookups of the rule changed anything.
     */
    boolean apply(int subtable) {
        FontTable table = this.table;
        int glyph = this.buffer.glyphs[this.buffer.index];
        switch (table.u16(subtable)) {
            case 1 -> {
                int index = GlyphSets.getCoverageIndex(table, GlyphSets.resolve(table, subtable, subtable + 2), glyph);
                return index >= 0 && index < table.u16(subtable + 4) && this.applyRules(GlyphSets.resolve(table, subtable, subtable + 6 + index * 2), GlyphMatcher.GLYPH, 0);
            }
            case 2 -> {
                if (GlyphSets.getCoverageIndex(table, GlyphSets.resolve(table, subtable, subtable + 2), glyph) < 0) {
                    return false;
                }
                int classes = GlyphSets.resolve(table, subtable, subtable + 4);
                int index = GlyphSets.getClass(table, classes, glyph);
                return index < table.u16(subtable + 6) && this.applyRules(GlyphSets.resolve(table, subtable, subtable + 8 + index * 2), GlyphMatcher.CLASS, classes);
            }
            case 3 -> {
                int count = table.u16(subtable + 2);
                if (count == 0 || GlyphSets.getCoverageIndex(table, GlyphSets.resolve(table, subtable, subtable + 6), glyph) < 0) {
                    return false;
                }
                int[] positions = this.getPositions();
                int end = this.matchInput(count, GlyphMatcher.COVERAGE, 0, subtable + 8, subtable, positions);
                if (end < 0) {
                    return false;
                }
                this.applyRecords(count, positions, end, subtable + 6 + count * 2, table.u16(subtable + 4));
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private boolean applyRules(int set, int mode, int classes) {
        if (set == 0) {
            return false;
        }
        FontTable table = this.table;
        int second = this.peekSecond(mode, classes);
        int ruleCount = table.u16(set);
        if (!this.matcher.spend(ruleCount)) {
            return false;
        }
        for (int i = 0; i < ruleCount; i++) {
            int rule = GlyphSets.resolve(table, set, set + 2 + i * 2);
            if (rule == 0) {
                continue;
            }
            int count = table.u16(rule);
            if (count == 0 || count > 1 && second != UNKNOWN_SECOND && second != table.u16(rule + 4)) {
                continue;
            }
            int[] positions = this.getPositions();
            int end = this.matchInput(count, mode, classes, rule + 4, 0, positions);
            if (end >= 0) {
                this.applyRecords(count, positions, end, rule + 4 + (count - 1) * 2, table.u16(rule + 2));
                return true;
            }
        }
        return false;
    }

    /**
     * Applies the first rule of a chained contextual subtable that matches at the next glyph of the buffer, and moves the buffer behind the input.
     *
     * @param subtable Where the subtable starts.
     * @return False if no rule matches. Then nothing changed. True doesn't mean that the lookups of the rule changed anything.
     */
    boolean applyChained(int subtable) {
        FontTable table = this.table;
        int glyph = this.buffer.glyphs[this.buffer.index];
        switch (table.u16(subtable)) {
            case 1 -> {
                int index = GlyphSets.getCoverageIndex(table, GlyphSets.resolve(table, subtable, subtable + 2), glyph);
                return index >= 0 && index < table.u16(subtable + 4) && this.applyChainedRules(GlyphSets.resolve(table, subtable, subtable + 6 + index * 2), GlyphMatcher.GLYPH, 0, 0, 0);
            }
            case 2 -> {
                if (GlyphSets.getCoverageIndex(table, GlyphSets.resolve(table, subtable, subtable + 2), glyph) < 0) {
                    return false;
                }
                int classes = GlyphSets.resolve(table, subtable, subtable + 6);
                int index = GlyphSets.getClass(table, classes, glyph);
                return index < table.u16(subtable + 10) && this.applyChainedRules(GlyphSets.resolve(table, subtable, subtable + 12 + index * 2), GlyphMatcher.CLASS, GlyphSets.resolve(table, subtable, subtable + 4), classes, GlyphSets.resolve(table, subtable, subtable + 8));
            }
            case 3 -> {
                int backtrack = subtable + 2;
                int input = backtrack + 2 + table.u16(backtrack) * 2;
                int count = table.u16(input);
                if (count == 0 || GlyphSets.getCoverageIndex(table, GlyphSets.resolve(table, subtable, input + 2), glyph) < 0) {
                    return false;
                }
                return this.applyChainedRule(backtrack, input, input + 4, input + 2 + count * 2, GlyphMatcher.COVERAGE, 0, 0, 0, subtable);
            }
            default -> {
                return false;
            }
        }
    }

    private boolean applyChainedRules(int set, int mode, int backtrackClasses, int inputClasses, int lookaheadClasses) {
        if (set == 0) {
            return false;
        }
        FontTable table = this.table;
        int second = this.peekSecond(mode, inputClasses);
        int ruleCount = table.u16(set);
        if (!this.matcher.spend(ruleCount)) {
            return false;
        }
        for (int i = 0; i < ruleCount; i++) {
            int rule = GlyphSets.resolve(table, set, set + 2 + i * 2);
            if (rule == 0) {
                continue;
            }
            int input = rule + 2 + table.u16(rule) * 2;
            int count = table.u16(input);
            if (count == 0 || count > 1 && second != UNKNOWN_SECOND && second != table.u16(input + 2)) {
                continue;
            }
            if (this.applyChainedRule(rule, input, input + 2, input + 2 + (count - 1) * 2, mode, backtrackClasses, inputClasses, lookaheadClasses, 0)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param backtrack Where the number of glyphs before the input is, followed by one value for each.
     * @param input Where the number of input glyphs is.
     * @param inputValues The values for the input glyphs behind the first one.
     * @param lookahead Where the number of glyphs behind the input is, followed by their values, and then by the lookups to call.
     */
    private boolean applyChainedRule(int backtrack, int input, int inputValues, int lookahead, int mode, int backtrackClasses, int inputClasses, int lookaheadClasses, int base) {
        int count = this.table.u16(input);
        int[] positions = this.getPositions();
        int end = this.matchInput(count, mode, inputClasses, inputValues, base, positions);
        if (end < 0 || !this.matchLookahead(end, this.table.u16(lookahead), mode, lookaheadClasses, lookahead + 2, base) || !this.matchBacktrack(this.table.u16(backtrack), mode, backtrackClasses, backtrack + 2, base)) {
            return false;
        }
        int records = lookahead + 2 + this.table.u16(lookahead) * 2;
        this.applyRecords(count, positions, end, records + 2, this.table.u16(records));
        return true;
    }

    /**
     * Finds out what the second glyph of a sequence would be. Sets can have hundreds of rules, and most of them fail there.
     *
     * @return The glyph or its class, {@link #NO_SECOND} if there is none, or {@link #UNKNOWN_SECOND} if it can depend on the rule.
     */
    private int peekSecond(int mode, int classes) {
        int i = this.matcher.peek(this.buffer.index);
        if (i < 0) {
            return (i == GlyphMatcher.NOTHING) ? NO_SECOND : UNKNOWN_SECOND;
        }
        return (mode == GlyphMatcher.CLASS) ? GlyphSets.getClass(this.table, classes, this.buffer.glyphs[i]) : this.buffer.glyphs[i];
    }

    /**
     * Matches the glyphs that a lookup changes. The first one is the next glyph of the buffer, which is already known to match.<br><br>
     *
     * Marks between the parts of a ligature belong to one of its parts. They must only match together with marks of the same part, because the other ones aren't next to them on the screen.
     *
     * @param values The values for all glyphs behind the first one, 16 bits each.
     * @param base Where the offsets of coverage tables start.
     * @param positions Gets the places of the glyphs.
     * @return The end of the sequence, or -1 if it doesn't match.
     */
    int matchInput(int count, int mode, int classes, int values, int base, int[] positions) {
        if (count > MAX_LENGTH) {
            return -1;
        }
        GlyphBuffer buffer = this.buffer;
        int first = buffer.index;
        int syllable = this.matcher.getSyllableLimit(first);
        int firstId = buffer.getLigatureId(first);
        int firstComponent = buffer.getLigatureComponent(first);
        int position = first;
        positions[0] = first;
        for (int i = 1; i < count; i++) {
            position = this.matcher.next(position, false, syllable, mode, classes, this.getValue(values + (i - 1) * 2, mode, base));
            if (position < 0) {
                return -1;
            }
            positions[i] = position;
            int id = buffer.getLigatureId(position);
            int component = buffer.getLigatureComponent(position);
            if (firstId != 0 && firstComponent != 0) {
                if ((id != firstId || component != firstComponent) && !this.isLigatureIgnored(firstId)) {
                    return -1;
                }
            } else if (id != 0 && component != 0 && id != firstId) {
                return -1;
            }
        }
        return position + 1;
    }

    /**
     * If the lookup doesn't see the ligature that the marks belong to. Then it also doesn't matter which part of it they belong to.
     */
    private boolean isLigatureIgnored(int id) {
        for (int i = this.buffer.outputLength - 1; i >= 0 && this.buffer.getLigatureId(i) == id; i--) {
            if (this.buffer.getLigatureComponent(i) == 0) {
                return !this.matcher.accepts(i);
            }
        }
        return false;
    }

    private int getValue(int position, int mode, int base) {
        return (mode == GlyphMatcher.COVERAGE) ? GlyphSets.resolve(this.table, base, position) : this.table.u16(position);
    }

    /**
     * If the glyphs behind the input match.
     *
     * @param start Where they start.
     */
    boolean matchLookahead(int start, int count, int mode, int classes, int values, int base) {
        int position = start - 1;
        int syllable = this.matcher.getSyllableLimit(this.buffer.index);
        for (int i = 0; i < count; i++) {
            position = this.matcher.next(position, true, syllable, mode, classes, this.getValue(values + i * 2, mode, base));
            if (position < 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * If the glyphs in front of the input match, starting with the one next to it.
     */
    private boolean matchBacktrack(int count, int mode, int classes, int values, int base) {
        return this.matchBacktrack(this.buffer.outputLength, count, mode, classes, values, base);
    }

    /**
     * If the glyphs in front of a certain place match, starting with the one next to it.
     *
     * @param end Behind the first glyph to compare.
     */
    boolean matchBacktrack(int end, int count, int mode, int classes, int values, int base) {
        int syllable = this.matcher.getSyllableLimit(this.buffer.index);
        int position = end;
        for (int i = 0; i < count; i++) {
            position = this.matcher.previous(position, true, syllable, mode, classes, this.getValue(values + i * 2, mode, base));
            if (position < 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Calls the lookups of a rule that matched. Every record has the number of an input glyph, and the lookup to apply to it. Lookups can change the number of glyphs, so the places of the ones behind
     * them get adjusted each time. That's not exactly specified, and fonts depend on these rules.
     *
     * @param end The end of the matched input.
     */
    private void applyRecords(int count, int[] positions, int end, int records, int recordCount) {
        GlyphBuffer buffer = this.buffer;
        // Glyphs that are done can get visited again, so all places are the ones in the output
        int shift = buffer.outputLength - buffer.index;
        end += shift;
        for (int i = 0; i < count; i++) {
            positions[i] += shift;
        }
        for (int i = 0; i < recordCount; i++) {
            int sequenceIndex = this.table.u16(records + i * 4);
            if (sequenceIndex >= count) {
                continue;
            }
            int before = buffer.outputLength + buffer.length - buffer.index;
            // Earlier lookups can have removed glyphs
            if (positions[sequenceIndex] >= before) {
                continue;
            }
            if (!this.engine.hasRemainingCalls()) {
                break;
            }
            buffer.moveTo(positions[sequenceIndex]);
            if (!this.engine.applyNested(this.table.u16(records + i * 4 + 2))) {
                continue;
            }
            int added = buffer.outputLength + buffer.length - buffer.index - before;
            if (added == 0) {
                continue;
            }
            end += added;
            if (end < positions[sequenceIndex]) {
                // More glyphs disappeared than there were in the sequence. It never ends before the current glyph
                added += positions[sequenceIndex] - end;
                end = positions[sequenceIndex];
            }
            int next = sequenceIndex + 1;
            if (added > 0) {
                if (added + count > MAX_LENGTH) {
                    break;
                }
            } else {
                // The glyphs directly behind the current one are the ones that disappeared
                added = Math.max(added, next - count);
                next -= added;
            }
            System.arraycopy(positions, next, positions, next + added, count - next);
            next += added;
            count += added;
            for (int j = sequenceIndex + 1; j < next; j++) {
                positions[j] = positions[j - 1] + 1;
            }
            for (int j = next; j < count; j++) {
                positions[j] += added;
            }
        }
        buffer.moveTo(Math.min(end, buffer.outputLength + buffer.length - buffer.index));
    }

}
