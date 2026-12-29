package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeCacheTest {

    /**
     * The font doesn't have an italic version, so its letters have to get tilted.
     */
    @Test
    void lettersWithoutAnItalicFontLeanToTheRight() {
        Frame frame = new AssScene().event("{\\fs100\\i1}l").render(0);
        Box box = frame.getBox();
        assertTrue(frame.getBoxBetween(box.top(), box.top() + 5).left() > (frame.getBoxBetween(box.bottom() - 5, box.bottom()).right()));
    }

    /**
     * If a line had another direction than the letters, there would be holes where they cross. The line changes how positions get rounded, so the edges of the letters are allowed to be a bit different.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\\u1", "\\s1"})
    void linesDoNotCutHolesIntoLetters(String tag) {
        Frame normal = new AssScene().event("{\\fs100}gg").render(0);
        Frame crossed = new AssScene().event("{\\fs100" + tag + "}gg").render(0);
        assertTrue(crossed.getBox().width() > normal.getBox().width());
        for (int y = 0; y < normal.height(); y++) {
            for (int x = 0; x < normal.width(); x++) assertTrue(crossed.getAlpha(x, y) > (normal.getAlpha(x, y) - 64));
        }
    }

}
