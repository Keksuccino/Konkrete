package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;

/**
 * Splits the text of a buffer into syllables, and stores the result as described in {@link Syllables}.
 */
final class SyllableFinder {

    private final SyllableGrammar grammar;
    /** The kind for single characters that don't fit to any rule. */
    private final int noSyllable;
    private int[] categories = new int[64];
    /** For every category the index of its glyph. Glyphs that are missing here belong to the syllable before them, if there is one. */
    private int[] indices = new int[65];
    private int length;

    SyllableFinder(SyllableGrammar grammar, int noSyllable) {
        this.grammar = grammar;
        this.noSyllable = noSyllable;
    }

    void start(GlyphBuffer buffer) {
        this.length = 0;
        if (this.categories.length < buffer.length) {
            this.categories = new int[buffer.length * 2];
            this.indices = new int[buffer.length * 2 + 1];
        }
    }

    /**
     * Adds the next glyph that the grammar gets to see.
     */
    void add(int index, int category) {
        this.categories[this.length] = category;
        this.indices[this.length++] = index;
    }

    void finish(GlyphBuffer buffer) {
        this.indices[this.length] = buffer.length;
        for (int i = 0; i < this.indices[0]; i++) {
            buffer.setSyllable(i, this.noSyllable);
        }
        int serial = 1;
        for (int start = 0; start < this.length;) {
            int match = this.grammar.match(this.categories, start, this.length);
            int kind = (match < 0) ? this.noSyllable : match & Syllables.KIND_MASK;
            int end = (match < 0) ? start + 1 : match >> 4;
            for (int i = this.indices[start]; i < this.indices[end]; i++) {
                buffer.setSyllable(i, serial << 4 | kind);
            }
            serial = (serial == 15) ? 1 : serial + 1;
            start = end;
        }
    }

    /**
     * All steps together for text where the grammar gets to see every glyph.
     */
    void find(GlyphBuffer buffer) {
        this.start(buffer);
        for (int i = 0; i < buffer.length; i++) {
            this.add(i, Syllables.getCategory(buffer, i));
        }
        this.finish(buffer);
    }

}
