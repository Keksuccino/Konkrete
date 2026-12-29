package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.AssLine;
import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import de.keksuccino.persephone.media.subtitle.font.FontSelection;
import de.keksuccino.persephone.media.subtitle.font.SelectedFont;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.shape.BidiText;
import de.keksuccino.persephone.media.subtitle.shape.GlyphRun;
import de.keksuccino.persephone.media.subtitle.shape.TextShaper;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Finds the fonts and the glyphs for the text of an event. The result doesn't depend on sizes, colors or positions.
 */
final class LineShaper {

    /** The encoding of a style that lets the first letter decide about the direction of the text. */
    static final int AUTOMATIC_DIRECTION = -1;
    /** In vertical fonts, characters from here on lie on their side, so they stand upright when the text gets rotated by 90 degrees. Latin letters and the like don't. */
    private static final int FIRST_ROTATED_CHARACTER = 0x2F1;
    private static final int ZERO_WIDTH_NON_JOINER = 0x200C;
    private static final int ZERO_WIDTH_JOINER = 0x200D;
    /** Draws a key around the character before it, for emojis that show the keys of a phone. */
    private static final int KEYCAP = 0x20E3;

    private final AssScript script;
    private final SubtitleFonts fonts;
    private final TextShaper shaper = new TextShaper();
    private final BidiText bidi = new BidiText();
    private final GlyphRun shaped = new GlyphRun();
    private Character.UnicodeScript[] scripts = {};
    /** The font of every run. */
    private FontSelection[] selections = {};

    LineShaper(@NotNull AssScript script, @NotNull SubtitleFonts fonts) {
        this.script = script;
        this.fonts = fonts;
    }

    void shape(int @NotNull [] characters, @NotNull EventState state, @NotNull ShapedLine target) {
        target.reset(characters);
        int length = target.length;
        if (this.scripts.length < length) this.scripts = new Character.UnicodeScript[length];
        BidiText.resolveScripts(characters, 0, length, this.scripts);
        this.selectFonts(target, state);
        // Text with a fixed direction gets ordered piece by piece, so tags inside of it separate its directions
        boolean whole = state.encoding == AUTOMATIC_DIRECTION;
        if (BidiText.hasRightToLeft(characters, 0, length)) this.findDirections(target, state, whole);

        int start = 0;
        while (start < length) {
            int end = start + 1;
            while ((end < length) && this.belongsTogether(target, state, end, whole)) end++;
            if (state.runs[target.glyphs[start].run].drawing == null) this.shapeRun(target, state, start, end, whole);
            start = end;
        }
    }

    private void selectFonts(@NotNull ShapedLine line, @NotNull EventState state) {
        if (this.selections.length < state.runCount) this.selections = new FontSelection[Math.max(state.runCount, this.selections.length * 2)];
        FontSelection selection = null;
        TextStyle selected = null;
        for (int i = 0; i < state.runCount; i++) {
            TextRun run = state.runs[i];
            if (run.drawing != null) {
                addDrawing(line.glyphs[run.start], i);
                continue;
            }
            TextStyle style = run.style;
            if ((selected == null) || (style.weight != selected.weight) || (style.italic != selected.italic) || !style.fontName.equals(selected.fontName)) {
                selection = this.fonts.select(style.fontName, style.weight, style.italic);
                selected = style;
            }
            this.selections[i] = selection;
            for (int j = run.start; j < run.end; j++) {
                Glyph glyph = line.glyphs[j];
                int character = line.characters[j];
                glyph.character = character;
                glyph.run = i;
                glyph.next = null;
                glyph.unused = true;
                glyph.id = 0;
                glyph.shapedAdvance = 0;
                glyph.shapedOffsetX = 0;
                glyph.shapedOffsetY = 0;
                glyph.rotated = selection.isVertical() && (character >= FIRST_ROTATED_CHARACTER);
                if (character < ' ') {
                    glyph.font = selection.getMain();
                } else if (CharacterData.isDefaultIgnorable(character)) {
                    // Any font can shape it, so it belongs to the text before it
                    glyph.font = (run.startsSegment && (j == run.start)) ? selection.getMain() : line.glyphs[j - 1].font;
                } else {
                    glyph.font = selection.find(character);
                    if ((character == KEYCAP) && (style.spacing == 0.0) && !selection.isVertical()) this.joinKeycap(line, run.start, j);
                }
            }
        }
    }

    /**
     * Lets the font of a keycap also draw the digit before it. Fonts for text have the digit but not the key, and only a single font can put both together. Without that, there would be an empty key behind the digit.
     *
     * @param start The first character that can belong to it.
     */
    private void joinKeycap(@NotNull ShapedLine line, int start, int keycap) {
        int digit = keycap - 1;
        // There usually is a variation selector between them
        while ((digit > start) && CharacterData.isDefaultIgnorable(line.characters[digit])) digit--;
        SelectedFont font = line.glyphs[keycap].font;
        if ((digit < start) || (line.characters[digit] <= ' ') || (font.font().getGlyph(line.characters[digit]) == 0)) return;
        for (int i = digit; i <= keycap; i++) {
            line.glyphs[i].font = font;
            // Without any letters in the text, they would have different ones
            this.scripts[i] = this.scripts[digit];
        }
    }

    /**
     * Drawings don't have a font, so scripts with nothing else never need one.
     */
    private static void addDrawing(@NotNull Glyph glyph, int run) {
        glyph.character = AssLine.DRAWING;
        glyph.run = run;
        glyph.font = null;
        glyph.next = null;
        glyph.unused = false;
        glyph.rotated = false;
    }

    private void findDirections(@NotNull ShapedLine line, @NotNull EventState state, boolean whole) {
        line.rightToLeft = true;
        line.prepareLevels();
        int start = 0;
        for (int i = 0; i < line.length; i++) {
            boolean end = (i == (line.length - 1)) || isParagraphSeparator(line.characters[i]) || (!whole && this.isSeparated(line, state, i + 1));
            line.paragraphEnds[i] = end;
            if (!end) continue;
            int level = this.bidi.getLevels(line.characters, start, i + 1, whole, false, line.levels);
            Arrays.fill(line.paragraphLevels, start, i + 1, (byte) level);
            start = i + 1;
        }
    }

    private static boolean isParagraphSeparator(int character) {
        return Character.getDirectionality(character) == Character.DIRECTIONALITY_PARAGRAPH_SEPARATOR;
    }

    /**
     * If a character of a text with a fixed direction isn't connected to the one before it, because it starts a segment or because there is additional space between them.
     */
    private boolean isSeparated(@NotNull ShapedLine line, @NotNull EventState state, int index) {
        if (startsSegment(line, state, index)) return true;
        return state.runs[line.glyphs[index - 1].run].style.spacing != 0.0;
    }

    private static boolean startsSegment(@NotNull ShapedLine line, @NotNull EventState state, int index) {
        TextRun run = state.runs[line.glyphs[index].run];
        return run.startsSegment && (run.start == index);
    }

    /**
     * If a character gets shaped together with the one before it.
     */
    private boolean belongsTogether(@NotNull ShapedLine line, @NotNull EventState state, int index, boolean whole) {
        Glyph glyph = line.glyphs[index];
        Glyph before = line.glyphs[index - 1];
        if ((glyph.font != before.font) || (glyph.rotated != before.rotated) || (this.scripts[index] != this.scripts[index - 1])) return false;
        if (startsSegment(line, state, index) || (!whole && (state.runs[glyph.run].style.spacing != 0.0))) return false;
        return !line.rightToLeft || (line.levels[index] == line.levels[index - 1]);
    }

    private void shapeRun(@NotNull ShapedLine line, @NotNull EventState state, int start, int end, boolean whole) {
        int contextStart = start;
        int contextEnd = end;
        if (whole) {
            contextStart = 0;
            contextEnd = line.length;
        } else {
            if ((start > 0) && !startsSegment(line, state, start) && isJoiner(line.characters[start - 1])) contextStart--;
            if ((end < line.length) && !startsSegment(line, state, end) && isJoiner(line.characters[end])) contextEnd++;
        }
        Glyph first = line.glyphs[start];
        boolean rightToLeft = line.rightToLeft && ((line.levels[start] & 1) != 0);
        boolean ligatures = state.runs[first.run].style.spacing == 0.0;
        GlyphRun shaped = this.shaped;
        this.shaper.shape(first.font.font(), line.characters, start, end, contextStart, contextEnd, this.scripts[start], this.script.getLanguage(), rightToLeft, this.selections[first.run].isVertical(), this.script.isKerned(), ligatures, shaped);
        for (int i = 0; i < shaped.length; i++) {
            Glyph glyph = line.glyphs[shaped.cluster[i]];
            if (glyph.unused) {
                glyph.unused = false;
            } else {
                glyph = this.addGlyph(line, glyph);
            }
            glyph.id = shaped.glyph[i];
            glyph.shapedAdvance = shaped.advanceX[i];
            glyph.shapedOffsetX = shaped.offsetX[i];
            glyph.shapedOffsetY = -shaped.offsetY[i];
        }
        for (int i = start; i < end; i++) {
            // Not visible anymore, but it still counts when the width of a line gets measured
            if (line.glyphs[i].unused) line.glyphs[i].id = first.font.font().getGlyph(line.characters[i]);
        }
    }

    private static boolean isJoiner(int character) {
        return (character == ZERO_WIDTH_NON_JOINER) || (character == ZERO_WIDTH_JOINER);
    }

    /**
     * Adds another glyph to a character.
     */
    @NotNull
    private Glyph addGlyph(@NotNull ShapedLine line, @NotNull Glyph first) {
        Glyph last = first;
        while (last.next != null) last = last.next;
        Glyph glyph = line.addGlyph();
        glyph.character = first.character;
        glyph.run = first.run;
        glyph.font = first.font;
        glyph.rotated = first.rotated;
        glyph.unused = false;
        glyph.next = null;
        last.next = glyph;
        return glyph;
    }

}
