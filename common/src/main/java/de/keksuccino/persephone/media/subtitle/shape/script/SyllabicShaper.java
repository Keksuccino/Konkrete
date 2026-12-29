package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import de.keksuccino.persephone.media.subtitle.shape.unicode.Compositions;
import org.jetbrains.annotations.NotNull;

/**
 * The base of all shapers that work syllable by syllable. The text has the characters in the order in which they get spoken, but some of them stand somewhere else in the syllable. All of these shapers do the
 * same steps between the features of the font: they split the text into syllables, give the broken ones a dotted circle, and change the order of the glyphs in every syllable. {@link Syllables} describes how the
 * glyphs remember their syllable.
 */
abstract class SyllabicShaper extends ScriptShaper {

    final SyllableFinder finder;
    private int circleGlyph;

    /**
     * @param noSyllable The kind for single characters that don't fit to any rule of the grammar.
     */
    SyllabicShaper(SyllableGrammar grammar, int noSyllable) {
        this.finder = new SyllableFinder(grammar, noSyllable);
    }

    @Override
    public void initialize(@NotNull FeatureMap features, @NotNull OpenTypeFont font) {
        this.circleGlyph = font.getGlyph(CharacterData.DOTTED_CIRCLE);
    }

    @Override
    @NotNull
    public CompositionMode getCompositionMode() {
        return CompositionMode.DECOMPOSED_FIRST;
    }

    @Override
    public boolean hasFallbackPositions() {
        return false;
    }

    @Override
    public int compose(@NotNull Compositions compositions, int first, int second) {
        // The parts of split vowel signs have different places, so they must stay apart
        return CharacterData.isMark(Character.getType(first)) ? 0 : compositions.compose(first, second);
    }

    /**
     * Gives broken syllables a dotted circle, so that their marks have something to sit on. Nothing happens if the font has none.
     *
     * @param broken The kind of the broken syllables.
     * @param category The category of the circle.
     * @param repha The category of a character that has to stay in front of the circle, or -1.
     */
    void insertDottedCircles(GlyphBuffer buffer, LookupEngine engine, int broken, int category, int position, int repha) {
        if (this.circleGlyph == 0) {
            return;
        }
        engine.announceGlyph(this.circleGlyph);
        int last = 0;
        buffer.startOutput();
        while (buffer.index < buffer.length) {
            int syllable = buffer.getSyllable(buffer.index);
            if (syllable != last && (syllable & Syllables.KIND_MASK) == broken) {
                last = syllable;
                int cluster = buffer.clusters[buffer.index];
                int mask = buffer.masks[buffer.index];
                while (buffer.index < buffer.length && buffer.getSyllable(buffer.index) == syllable && Syllables.getCategory(buffer, buffer.index) == repha) {
                    buffer.next();
                }
                int circle = buffer.insert(CharacterData.DOTTED_CIRCLE, this.circleGlyph, cluster, mask);
                if (circle >= 0) {
                    Syllables.set(buffer, circle, category, position);
                    buffer.setSyllable(circle, syllable);
                }
            } else {
                buffer.next();
            }
        }
        buffer.finishOutput();
    }

}
