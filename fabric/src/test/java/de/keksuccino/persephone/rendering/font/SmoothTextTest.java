package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SmoothTextTest {

    private static final float TOLERANCE = 1.0E-3F;

    private static SmoothFont font;

    @BeforeAll
    static void loadFont() {
        font = TestFonts.font(TestFonts.BASE, TestFonts.COLOR_EMOJI);
    }

    @ParameterizedTest
    @EnumSource(TextAlignment.class)
    void caretsAndPositionsBelongTogether(TextAlignment alignment) {
        SmoothText text = SmoothText.of(font, "Hello 😀👍🏽 world\nSecond line\n", TextSettings.builder().size(14.0F).lineSpacing(3.0F).letterSpacing(1.0F).alignment(alignment).build());
        assertEquals(3, text.getLineCount());
        for (int index = 0; index <= text.getText().length(); index = text.getText().offsetByCodePoints(index, (index < text.getText().length()) ? 1 : 0) + ((index == text.getText().length()) ? 1 : 0)) {
            float x = text.getCaretX(index);
            float y = text.getCaretY(index) + 1.0F;
            int found = text.getCaretAt(x, y);
            assertEquals(x, text.getCaretX(found), TOLERANCE, "caret at " + index);
            assertEquals(text.getLineOf(index), text.getLineOf(found));
        }
    }

    @Test
    void indexesBelongToTheVisibleText() {
        SmoothText text = SmoothText.of(font, "§aa😀b", TextSettings.DEFAULT);
        assertEquals("a😀b", text.getText());
        // The emoji consists of two chars
        assertEquals(1, text.getCharacterAt(text.getCaretX(1) + 1.0F, 1.0F));
        assertEquals(3, text.getCharacterAt(text.getCaretX(3) + 1.0F, 1.0F));
        assertEquals(4, text.getCaretAt(1000.0F, 1.0F));
        assertEquals(0, text.getCaretAt(-1000.0F, 1.0F));
        assertEquals(-1, text.getCharacterAt(-1.0F, 1.0F));
        assertEquals(-1, text.getCharacterAt(text.getWidth() + 1.0F, 1.0F));
        assertEquals(-1, text.getCharacterAt(1.0F, text.getHeight() + 1.0F));
    }

    @Test
    void textFieldsSeeFormattingCodes() {
        SmoothText text = SmoothText.of(font, "§aa", TextSettings.builder().formattingCodes(false).build());
        assertEquals("§aa", text.getText());
        assertTrue(text.getCaretX(3) > text.getCaretX(2));
    }

    @Test
    void measuringFollowsTheSettingForFormattingCodes() {
        TextSettings formatted = TextSettings.builder().multiline(false).build();
        TextSettings unformatted = formatted.toBuilder().formattingCodes(false).build();
        String text = "§lbold §cred";
        float unformattedWidth = SmoothText.of(font, text, unformatted).getWidth();
        assertTrue(unformattedWidth > SmoothText.of(font, text, formatted).getWidth());
        // Twice, because the font remembers the layouts and must never mix them up
        for (int i = 0; i < 2; i++) {
            assertEquals(unformattedWidth, SmoothTextRenderer.getWidth(font, text, unformatted), TOLERANCE);
            assertEquals(SmoothText.of(font, text, formatted).getWidth(), SmoothTextRenderer.getWidth(font, text, formatted), TOLERANCE);
        }
    }

    @Test
    void clicksFindTheOriginalStyle() {
        Style link = Style.EMPTY.withInsertion("link");
        SmoothText text = SmoothText.of(font, Component.literal("click ").append(Component.literal("here").setStyle(link)), TextSettings.builder().alignment(TextAlignment.RIGHT).build());
        assertEquals(link, text.getStyleAt(-1.0F, 1.0F));
        Style other = text.getStyleAt(text.getLineX(0) + 1.0F, 1.0F);
        assertNotNull(other);
        assertNull(other.getInsertion());
        assertNull(text.getStyleAt(1.0F, 1.0F));
    }

    @Test
    void theEllipsisIsNoCharacter() {
        SmoothText text = SmoothText.of(font, "a\nb", TextSettings.builder().maxLines(1).build());
        assertTrue(text.isShortened());
        assertEquals(0, text.getCharacterAt(1.0F, 1.0F));
        assertEquals(-1, text.getCharacterAt(text.getWidth() - 1.0F, 1.0F));
        assertEquals(text.getCaretX(1), text.getCaretX(3), "hidden text is at the end of the visible one");
    }

    @Test
    void selectionsHaveOneAreaPerLine() {
        SmoothText text = SmoothText.of(font, "alpha beta gamma", TextSettings.builder().maxWidth(SmoothTextRenderer.getWidth(font, "alpha beta", 10.0F) + 0.1F).build());
        assertEquals(2, text.getLineCount());
        List<GuiArea> areas = text.getAreas(13, 6);
        assertEquals(2, areas.size());
        assertEquals(text.getCaretX(6), areas.getFirst().x(), TOLERANCE);
        assertEquals(text.getLineWidth(0), areas.getFirst().right(), TOLERANCE);
        assertEquals(0.0F, areas.getLast().x(), TOLERANCE);
        assertEquals(text.getCaretX(13), areas.getLast().right(), TOLERANCE);
        assertEquals(text.getLineHeight(), areas.getLast().y(), TOLERANCE);
        assertTrue(text.getAreas(3, 3).isEmpty());
    }

    @Test
    void emptyTextHasNoSize() {
        SmoothText text = SmoothText.of(font, "", TextSettings.DEFAULT);
        assertEquals(0.0F, text.getHeight());
        assertEquals(0.0F, text.getCaretX(0));
        assertEquals(0, text.getCaretAt(5.0F, 5.0F));
        assertEquals(-1, text.getCharacterAt(5.0F, 5.0F));
        assertTrue(text.getAreas(0, 1).isEmpty());
    }

}
