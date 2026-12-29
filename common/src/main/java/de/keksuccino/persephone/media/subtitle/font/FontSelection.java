package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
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

    private final SubtitleFonts fonts;
    private final int weight;
    private final boolean italic;
    private final boolean vertical;
    /** All fonts of the family, the best one first. */
    private final List<SelectedFont> family;
    private final SelectedFont main;
    /** The fonts for characters that the main one doesn't have. */
    private final Map<Integer, SelectedFont> others = new HashMap<>();

    /**
     * @param family At least one font.
     */
    FontSelection(@NotNull SubtitleFonts fonts, @NotNull List<SelectedFont> family, int weight, boolean italic, boolean vertical) {
        this.fonts = fonts;
        this.weight = weight;
        this.italic = italic;
        this.vertical = vertical;
        this.family = family;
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
        SelectedFont fallback = this.fonts.findFallback(codepoint, this.weight, this.italic);
        return (fallback == null) ? this.main : fallback;
    }

    /**
     * If the text is vertical, because the name started with an "@". The fonts themselves don't change by that. Whoever draws the text has to turn the East Asian characters on their side, by 90
     * degrees counterclockwise, and place them with {@link OpenTypeFont#getVerticalAdvance(int)}. They stand upright again when the script rotates the complete text.
     */
    public boolean isVertical() {
        return this.vertical;
    }

}
