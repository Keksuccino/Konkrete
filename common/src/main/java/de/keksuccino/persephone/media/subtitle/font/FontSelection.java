package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The result of looking for a font by its name, weight and italic. One font is responsible for most of the text, and characters that it doesn't have come from others.<br><br>
 *
 * The same request to the same {@link SubtitleFonts} always gives the same object, until {@link SubtitleFonts#add(FontSource)} gets called. The same font always is the same {@link SelectedFont}, also
 * after that. So comparing them with <code>==</code> is enough.
 */
@ApiStatus.Internal
public final class FontSelection {

    /** Draws a key around the character before it, for emojis that show the keys of a phone. */
    public static final int KEYCAP = 0x20E3;

    private final SubtitleFonts fonts;
    private final int weight;
    private final boolean italic;
    private final boolean vertical;
    @Nullable
    private final String language;
    /** All fonts of the family, the best one first. */
    private final List<SelectedFont> family;
    /** The names of other families that come next. */
    private final List<String> otherFamilies;
    /** Their fonts, as soon as a character needs them. Looking for a name can mean to go through all fonts of the computer, so that must not happen again for every character. */
    private final Map<String, List<SelectedFont>> otherFonts = new HashMap<>();
    private final SelectedFont main;
    /** The fonts for characters that the main one doesn't have. */
    private final Map<Integer, SelectedFont> others = new HashMap<>();

    /**
     * @param family At least one font.
     * @param language Decides which font for Chinese characters is the first one.
     */
    FontSelection(@NotNull SubtitleFonts fonts, @NotNull List<SelectedFont> family, @NotNull List<String> otherFamilies, int weight, boolean italic, boolean vertical, @Nullable String language) {
        this.fonts = fonts;
        this.weight = weight;
        this.italic = italic;
        this.vertical = vertical;
        this.language = language;
        this.family = family;
        this.otherFamilies = otherFamilies;
        this.main = family.get(0);
    }

    /**
     * The font that got requested, or the replacement for it. The one for empty lines, and for characters that no font has.
     */
    @NotNull
    public SelectedFont getMain() {
        return this.main;
    }

    /**
     * The font for a character. Only depends on the character and the request, not on what got requested before. If no font has the character, it's {@link #getMain()}, and its glyph 0 is the box for missing glyphs.
     */
    @NotNull
    public SelectedFont find(int codepoint) {
        if (codepoint < ' ' || this.main.font().getGlyph(codepoint) != 0) return this.main;
        SelectedFont other = this.others.get(codepoint);
        if (other == null) {
            other = this.search(codepoint);
            this.others.put(codepoint, other);
        }
        return other;
    }

    @NotNull
    private SelectedFont search(int codepoint) {
        // Bold fonts often have less characters than the normal one of the same family
        for (SelectedFont font : this.family) {
            if (font.font().getGlyph(codepoint) != 0) return font;
        }
        for (String family : this.otherFamilies) {
            for (SelectedFont font : this.otherFonts.computeIfAbsent(family, name -> this.fonts.findFonts(name, this.weight, this.italic))) {
                if (font.font().getGlyph(codepoint) != 0) return font;
            }
        }
        SelectedFont fallback = this.fonts.findFallback(codepoint, this.weight, this.italic, this.language);
        return (fallback == null) ? this.main : fallback;
    }

    /**
     * Finds the digit that belongs to a {@link #KEYCAP}. It should get the font of the keycap, together with everything between them. Fonts for text have the digit but not the key, and only a single font can put both together. Without that,
     * there would be an empty key behind the digit.
     *
     * @param start The first character that can belong to it.
     * @param font The one of the keycap.
     * @return -1 if there is no digit, or if the font doesn't have it.
     */
    public static int findKeycapDigit(int @NotNull [] characters, int start, int keycap, @NotNull SelectedFont font) {
        int digit = keycap - 1;
        // There usually is a variation selector between them
        while ((digit > start) && CharacterData.isDefaultIgnorable(characters[digit])) digit--;
        return ((digit < start) || (characters[digit] <= ' ') || (font.font().getGlyph(characters[digit]) == 0)) ? -1 : digit;
    }

    /**
     * If the text is vertical, because the name started with an "@". The fonts themselves don't change by that. Whoever draws the text has to turn the East Asian characters on their side, by 90
     * degrees counterclockwise, and place them with {@link OpenTypeFont#getVerticalAdvance(int)}. They stand upright again when the script rotates the complete text.
     */
    public boolean isVertical() {
        return this.vertical;
    }

}
