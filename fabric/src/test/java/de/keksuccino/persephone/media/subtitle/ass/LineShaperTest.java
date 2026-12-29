package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineShaperTest {

    /**
     * The digit has to be on the key and not in front of it, so both together are as wide as the key alone. It doesn't matter if there are letters in the text, or a variation selector.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1\uFE0F\u20E3", "#\uFE0F\u20E3", "0\u20E3", "{\\an9}5\uFE0F\u20E3", "{\\1a&HFF&}HH{\\1a&H00&}7\uFE0F\u20E3"})
    void keycapsAreASingleGlyph(String text) {
        Frame key = new AssScene().event(text.replaceAll("[0-9#]\\uFE0F?\u20E3", "\u20E3")).render(0);
        Frame keycap = new AssScene().event(text).render(0);
        assertEquals(key.getBox(), keycap.getBox());
        assertFalse(Arrays.equals(key.pixels(), keycap.pixels()));
    }

    @Test
    void charactersCanComeFromDifferentFonts() {
        // Digits belong to every script, so only the font separates them
        Box separated = new AssScene().event("4{\\c&HFFFFFE&}\u65E5{\\c&HFFFFFF&}4").render(0).getBox();
        assertEquals(separated.width(), new AssScene().event("4\u65E54").render(0).getBox().width(), 1.0);
    }

    /**
     * The Chinese character for "one" is a horizontal line.
     */
    @Test
    void onlyEastAsianCharactersLieOnTheirSideInVerticalFonts() {
        Box normal = new AssScene().event("{\\pos(100,100)\\fnNoto Sans JP}\u4E00").render(0).getBox();
        Box vertical = new AssScene().event("{\\pos(100,100)\\fn@Noto Sans JP}\u4E00").render(0).getBox();
        assertTrue(normal.width() > (normal.height() * 4));
        assertTrue(vertical.height() > (vertical.width() * 4));
        assertEquals(new AssScene().event("{\\fnNoto Sans JP}l").render(0).getBox(), new AssScene().event("{\\fn@Noto Sans JP}l").render(0).getBox());
    }

}
