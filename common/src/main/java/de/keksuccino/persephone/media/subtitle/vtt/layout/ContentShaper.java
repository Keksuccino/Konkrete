package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.font.FontSelection;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.font.SelectedFont;
import de.keksuccino.persephone.media.subtitle.shape.BidiText;
import de.keksuccino.persephone.media.subtitle.shape.GlyphRun;
import de.keksuccino.persephone.media.subtitle.shape.TextShaper;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the fonts and the glyphs for the text of a cue. Keeps what it learned about fonts, so there should be one for all cues.
 */
final class ContentShaper {

    private final TextShaper shaper = new TextShaper();
    private final BidiText bidi = new BidiText();
    private final GlyphRun run = new GlyphRun();
    private Character.UnicodeScript[] scripts = {};

    /**
     * @param fonts The fonts of all elements, by {@link CueNode#getIndex()}.
     * @param vertical If characters can stand upright because the line goes down.
     */
    @NotNull
    ShapedText shape(@NotNull InlineContent content, @NotNull ElementFont @NotNull [] fonts, boolean vertical) {
        ShapedText text = new ShapedText(content);
        int length = text.length;
        if (this.scripts.length < length) this.scripts = new Character.UnicodeScript[Math.max(length, this.scripts.length * 2)];
        BidiText.resolveScripts(content.characters, 0, length, this.scripts);
        this.selectFonts(text, fonts, vertical);
        text.rightToLeft = BidiText.hasRightToLeft(content.characters, 0, length);
        if (text.rightToLeft) this.findDirections(text);
        int paragraphStart = 0;
        for (int start = 0; start < length; ) {
            int end = start + 1;
            if (text.fonts[start] == null) {
                if (content.characters[start] == InlineContent.LINE_BREAK) paragraphStart = end;
            } else {
                while ((end < length) && this.belongsTogether(text, fonts, end)) end++;
                int paragraphEnd = end;
                while ((paragraphEnd < length) && (content.characters[paragraphEnd] != InlineContent.LINE_BREAK)) paragraphEnd++;
                this.shapeRun(text, start, end, paragraphStart, paragraphEnd, fonts[content.getElement(start).getIndex()].size());
            }
            start = end;
        }
        // Uses the same memory, so everything else has to be done
        for (int i = 0; i < length; i++) this.shapeObject(text, i, fonts, vertical);
        addWidths(text, fonts);
        return text;
    }

    private void selectFonts(@NotNull ShapedText text, @NotNull ElementFont @NotNull [] fonts, boolean vertical) {
        InlineContent content = text.content;
        FontSelection selection = null;
        int runStart = 0;
        for (int i = 0; i < text.length; i++) {
            int character = content.characters[i];
            text.startsCluster[i] = true;
            if ((i == 0) || (content.nodes[i] != content.nodes[i - 1])) {
                FontSelection next = fonts[content.getElement(i).getIndex()].fonts();
                if (next != selection) runStart = i;
                selection = next;
            }
            if ((content.getObject(i) != null) || (character == InlineContent.LINE_BREAK)) {
                runStart = i + 1;
                continue;
            }
            boolean first = (i == runStart) || (text.fonts[i - 1] == null);
            boolean ignorable = CharacterData.isDefaultIgnorable(character);
            // Any font can shape it, so it belongs to the text before it
            text.fonts[i] = ignorable ? (first ? selection.getMain() : text.fonts[i - 1]) : selection.find(character);
            if (vertical) text.upright[i] = (!first && (ignorable || CharacterData.isMark(Character.getType(character)))) ? text.upright[i - 1] : CharacterData.isUpright(character);
            if (character == FontSelection.KEYCAP) this.joinKeycap(text, runStart, i);
        }
    }

    private void joinKeycap(@NotNull ShapedText text, int start, int keycap) {
        SelectedFont font = text.fonts[keycap];
        int digit = FontSelection.findKeycapDigit(text.content.characters, start, keycap, font);
        if (digit < 0) return;
        for (int i = digit; i <= keycap; i++) {
            text.fonts[i] = font;
            text.upright[i] = text.upright[digit];
            // Without any letters in the text, they would have different ones
            this.scripts[i] = this.scripts[digit];
        }
    }

    /**
     * Every line of the text has its own direction, which its first letter decides ({@code unicode-bidi: plaintext}).
     */
    private void findDirections(@NotNull ShapedText text) {
        int start = 0;
        for (int i = 0; i <= text.length; i++) {
            if ((i < text.length) && (text.content.characters[i] != InlineContent.LINE_BREAK)) continue;
            if ((i > start) && (this.bidi.getLevels(text.content.characters, start, i, true, true, text.levels) != 0)) text.rightToLeftParagraphs.set(start);
            start = i + 1;
        }
    }

    /**
     * If a character gets shaped together with the one before it. Tags that only change colors don't separate them, so letters connect over them.
     */
    private boolean belongsTogether(@NotNull ShapedText text, @NotNull ElementFont @NotNull [] fonts, int index) {
        if ((text.fonts[index] != text.fonts[index - 1]) || (text.upright[index] != text.upright[index - 1]) || (this.scripts[index] != this.scripts[index - 1]) || (text.levels[index] != text.levels[index - 1])) return false;
        CueNode element = text.content.getElement(index);
        CueNode before = text.content.getElement(index - 1);
        return (element == before) || (fonts[element.getIndex()].size() == fonts[before.getIndex()].size());
    }

    private void shapeRun(@NotNull ShapedText text, int start, int end, int contextStart, int contextEnd, double size) {
        OpenTypeFont font = text.fonts[start].font();
        String language = text.content.getElement(start).getLanguage();
        boolean backwards = (text.levels[start] & 1) != 0;
        this.shaper.shape(font, text.content.characters, start, end, contextStart, contextEnd, this.scripts[start], language.isEmpty() ? null : language, backwards, text.upright[start], true, true, this.run);
        for (int i = start; i < end; i++) text.startsCluster[i] = false;
        double scale = ElementFont.getScale(font, size);
        for (int i = 0; i < this.run.length; i++) {
            int character = this.run.cluster[i];
            if (!text.startsCluster[character]) text.glyphStarts[character] = text.glyphCount;
            text.startsCluster[character] = true;
            text.glyphCounts[character]++;
            text.addGlyph(this.run.glyph[i], this.run.advanceX[i] * scale, this.run.offsetX[i] * scale, -this.run.offsetY[i] * scale);
        }
    }

    /**
     * Shapes what is inside of an object. Does nothing for a line break.
     */
    private void shapeObject(@NotNull ShapedText text, int index, @NotNull ElementFont @NotNull [] fonts, boolean vertical) {
        InlineObject object = text.getObject(index);
        if (object == null) return;
        object.shapedText = this.shape(object.text, fonts, vertical && object.isRuby());
        if (object.annotation != null) object.shapedAnnotation = this.shape(object.annotation, fonts, vertical);
    }

    /**
     * Combined characters always need the space of one.
     */
    private static void addWidths(@NotNull ShapedText text, @NotNull ElementFont @NotNull [] fonts) {
        double position = 0.0;
        for (int i = 0; i < text.length; i++) {
            InlineObject object = text.getObject(i);
            if (object != null) {
                position += object.isRuby() ? Math.max(object.getTextWidth(), object.getAnnotationWidth()) : fonts[text.content.getElement(i).getIndex()].size();
            } else {
                for (int glyph = text.glyphStarts[i], end = glyph + text.glyphCounts[i]; glyph < end; glyph++) position += text.advances[glyph];
            }
            text.positions[i + 1] = position;
        }
    }

}
