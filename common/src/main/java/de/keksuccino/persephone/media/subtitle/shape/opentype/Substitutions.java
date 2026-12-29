package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;

/**
 * The lookup types of <code>GSUB</code>. Every method returns if the subtable fits to the next glyph of the buffer, and moves the buffer behind the glyphs it changed.
 */
final class Substitutions {

    private static final int MAX_RANDOM = 0x7FFFFFFF;

    private final LookupEngine engine;
    private final GlyphBuffer buffer;
    private final GlyphMatcher matcher;
    private final Contexts contexts;
    private FontTable table;
    private FeatureMap.Use use;
    private int randomState = 1;

    Substitutions(LookupEngine engine, GlyphBuffer buffer, GlyphMatcher matcher, Contexts contexts) {
        this.engine = engine;
        this.buffer = buffer;
        this.matcher = matcher;
        this.contexts = contexts;
    }

    /**
     * Fonts can ask for random forms. They have to be the same every time the text gets drawn.
     */
    void resetRandom() {
        this.randomState = 1;
    }

    void start(LayoutTable layout, FeatureMap.Use use) {
        this.table = layout.table;
        this.use = use;
        this.contexts.setTable(layout.table);
    }

    boolean apply(int type, int subtable) {
        return switch (type) {
            case 1 -> this.applySingle(subtable);
            case 2 -> this.applyMultiple(subtable);
            case 3 -> this.applyAlternate(subtable);
            case 4 -> this.applyLigature(subtable);
            case 5 -> this.contexts.apply(subtable);
            case 6 -> this.contexts.applyChained(subtable);
            default -> false;
        };
    }

    private int getCoverageIndex(int subtable, int glyph) {
        return GlyphSets.getCoverageIndex(this.table, GlyphSets.resolve(this.table, subtable, subtable + 2), glyph);
    }

    private void replace(int glyph) {
        this.engine.setGlyph(this.buffer.index, glyph, 0, 0);
        this.buffer.next();
    }

    /**
     * Type 1: replaces a glyph by adding a number to it, or with one out of a list.
     */
    private boolean applySingle(int subtable) {
        int glyph = this.buffer.glyphs[this.buffer.index];
        int index = this.getCoverageIndex(subtable, glyph);
        if (index < 0) {
            return false;
        }
        switch (this.table.u16(subtable)) {
            case 1 -> this.replace(glyph + this.table.u16(subtable + 4) & 0xFFFF);
            case 2 -> {
                if (index >= this.table.u16(subtable + 4)) {
                    return false;
                }
                this.replace(this.table.u16(subtable + 6 + index * 2));
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * Type 2: replaces a glyph with several ones, or with none.
     */
    private boolean applyMultiple(int subtable) {
        int index = this.getCoverageIndex(subtable, this.buffer.glyphs[this.buffer.index]);
        if (index < 0 || this.table.u16(subtable) != 1 || index >= this.table.u16(subtable + 4)) {
            return false;
        }
        int sequence = GlyphSets.resolve(this.table, subtable, subtable + 6 + index * 2);
        int count = (sequence == 0) ? 0 : this.table.u16(sequence);
        if (count == 1) {
            this.replace(this.table.u16(sequence + 2));
            return true;
        }
        if (count == 0) {
            this.buffer.delete();
            return true;
        }
        int guessedClass = this.buffer.isLigature(this.buffer.index) ? GlyphBuffer.BASE : 0;
        int ligature = this.buffer.getLigatureId(this.buffer.index);
        for (int i = 0; i < count; i++) {
            int target = this.buffer.insert();
            if (target < 0) {
                break;
            }
            if (ligature == 0) {
                // Marks behind the glyphs have to find the first one of them, and this number tells which one it is
                this.buffer.setLigatureMark(target, 0, i);
            }
            this.engine.setGlyph(target, this.table.u16(sequence + 2 + i * 2), guessedClass, GlyphBuffer.MULTIPLIED);
        }
        this.buffer.index++;
        return true;
    }

    /**
     * Type 3: replaces a glyph with one of several alternatives. The value of the feature is their number.
     */
    private boolean applyAlternate(int subtable) {
        int index = this.getCoverageIndex(subtable, this.buffer.glyphs[this.buffer.index]);
        if (index < 0 || this.table.u16(subtable) != 1 || index >= this.table.u16(subtable + 4)) {
            return false;
        }
        int set = GlyphSets.resolve(this.table, subtable, subtable + 6 + index * 2);
        int count = (set == 0) ? 0 : this.table.u16(set);
        if (count == 0) {
            return false;
        }
        int mask = this.use.mask;
        int alternative = (this.buffer.masks[this.buffer.index] & mask) >>> Integer.numberOfTrailingZeros(mask);
        if (alternative == FeatureMap.MAX_VALUE && this.use.random) {
            // The generator minstd_rand
            this.randomState = (int) (this.randomState * 48271L % MAX_RANDOM);
            alternative = this.randomState % count + 1;
        }
        if (alternative == 0 || alternative > count) {
            return false;
        }
        this.replace(this.table.u16(set + alternative * 2));
        return true;
    }

    /**
     * Type 4: replaces several glyphs with one.
     */
    private boolean applyLigature(int subtable) {
        int index = this.getCoverageIndex(subtable, this.buffer.glyphs[this.buffer.index]);
        if (index < 0 || this.table.u16(subtable) != 1 || index >= this.table.u16(subtable + 4)) {
            return false;
        }
        int set = GlyphSets.resolve(this.table, subtable, subtable + 6 + index * 2);
        if (set == 0) {
            return false;
        }
        int peeked = this.matcher.peek(this.buffer.index);
        int second = (peeked >= 0) ? this.buffer.glyphs[peeked] : -1;
        int[] positions = this.contexts.getPositions();
        int count = this.table.u16(set);
        if (!this.matcher.spend(count)) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            int ligature = GlyphSets.resolve(this.table, set, set + 2 + i * 2);
            int componentCount = (ligature == 0) ? 0 : this.table.u16(ligature + 2);
            if (componentCount == 0) {
                continue;
            }
            if (componentCount == 1) {
                this.replace(this.table.u16(ligature));
                return true;
            }
            // Most ligatures of a set already fail at the second glyph
            if (peeked != GlyphMatcher.UNSURE && second != this.table.u16(ligature + 4)) {
                continue;
            }
            int end = this.contexts.matchInput(componentCount, GlyphMatcher.GLYPH, 0, ligature + 4, 0, positions);
            if (end >= 0) {
                this.ligate(this.table.u16(ligature), componentCount, positions, end);
                return true;
            }
        }
        return false;
    }

    /**
     * Replaces the matched glyphs with a ligature. Marks between them come behind it, and get the number of the part that they belong to, so that <code>GPOS</code> can put them at the right place.<br><br>
     *
     * A letter with its marks isn't a real ligature, because the next marks still belong to all of it. And if everything is a mark, the result keeps the place on the ligature it's on.
     */
    private void ligate(int glyph, int count, int[] positions, int end) {
        GlyphBuffer buffer = this.buffer;
        buffer.mergeClusters(buffer.index, end);
        boolean onlyMarks = true;
        int totalComponents = 0;
        for (int i = 0; i < count; i++) {
            onlyMarks &= i == 0 || buffer.isMark(positions[i]);
            totalComponents += buffer.getComponentCount(positions[i]);
        }
        boolean baseWithMarks = onlyMarks && buffer.isBase(positions[0]);
        boolean markLigature = onlyMarks && buffer.isMark(positions[0]);
        boolean real = !baseWithMarks && !markLigature;
        int id = real ? buffer.nextLigatureId() : 0;
        int lastId = buffer.getLigatureId(buffer.index);
        int lastComponents = buffer.getComponentCount(buffer.index);
        int doneComponents = lastComponents;
        if (real) {
            buffer.setLigature(buffer.index, id, totalComponents);
            if (buffer.getCategory(buffer.index) == Character.NON_SPACING_MARK) {
                buffer.setCategory(buffer.index, Character.OTHER_LETTER);
            }
        }
        this.engine.setGlyph(buffer.index, glyph, real ? GlyphBuffer.LIGATURE : 0, GlyphBuffer.LIGATED);
        buffer.next();
        for (int i = 1; i < count; i++) {
            while (buffer.index < positions[i]) {
                if (real) {
                    int component = buffer.getLigatureComponent(buffer.index);
                    buffer.setLigatureMark(buffer.index, id, getNewComponent(component == 0 ? lastComponents : component, doneComponents, lastComponents));
                }
                buffer.next();
            }
            lastId = buffer.getLigatureId(buffer.index);
            lastComponents = buffer.getComponentCount(buffer.index);
            doneComponents += lastComponents;
            buffer.index++;
        }
        if (!markLigature && lastId != 0) {
            // The last part was a ligature itself, so the marks behind it still have the numbers of its parts
            for (int i = buffer.index; i < buffer.length && buffer.getLigatureId(i) == lastId; i++) {
                int component = buffer.getLigatureComponent(i);
                if (component == 0) {
                    break;
                }
                buffer.setLigatureMark(i, id, getNewComponent(component, doneComponents, lastComponents));
            }
        }
    }

    private static int getNewComponent(int component, int doneComponents, int lastComponents) {
        return doneComponents - lastComponents + Math.min(component, lastComponents);
    }

    /**
     * Type 8: replaces a single glyph between others. The only one that goes through the text from the end to the start.
     */
    boolean applyReverse(int subtable, int position) {
        FontTable table = this.table;
        int index = this.getCoverageIndex(subtable, this.buffer.glyphs[position]);
        if (index < 0 || table.u16(subtable) != 1) {
            return false;
        }
        int backtrackCount = table.u16(subtable + 4);
        int lookahead = subtable + 6 + backtrackCount * 2;
        int lookaheadCount = table.u16(lookahead);
        int substitutes = lookahead + 2 + lookaheadCount * 2;
        if (index >= table.u16(substitutes)) {
            return false;
        }
        this.buffer.index = position;
        if (!this.contexts.matchBacktrack(position, backtrackCount, GlyphMatcher.COVERAGE, 0, subtable + 6, subtable) || !this.contexts.matchLookahead(position + 1, lookaheadCount, GlyphMatcher.COVERAGE, 0, lookahead + 2, subtable)) {
            return false;
        }
        this.engine.setGlyph(position, table.u16(substitutes + 2 + index * 2), 0, 0);
        return true;
    }

}
