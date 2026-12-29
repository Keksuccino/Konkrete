package de.keksuccino.persephone.text;

import de.keksuccino.persephone.rendering.font.SmoothFont;
import de.keksuccino.persephone.rendering.font.SmoothTextRenderer;
import de.keksuccino.persephone.rendering.font.TestFonts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.resources.language.FormattedBidiReorder;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.ToFloatFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IndentedLineWrapperTest {

    /** Every character has a width of 1. */
    private static final StringSplitter SPLITTER = new StringSplitter((character, style) -> 1.0F);
    private static final ToFloatFunction<FormattedText> MEASURER = SPLITTER::stringWidth;

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "\"    • alpha beta gamma delta\" | 17 | \"    • alpha beta\" | \"gamma delta\" | 6",
            "\"      ◦ Value: some long value\" | 20 | \"      ◦ Value: some\" | \"long value\" | 8",
            "\"- $$key_name = The resolved name\" | 20 | \"- $$key_name = The\" | \"resolved name\" | 2",
            "\"  alpha beta gamma\" | 12 | \"  alpha beta\" | \"gamma\" | 2",
            "\"alpha beta gamma delta\" | 11 | \"alpha beta\" | \"gamma delta\" | 0",
            // Deep indentations would leave too little room for the text
            "\"       • alpha beta\" | 14 | \"       • alpha\" | \"beta\" | 0"
    })
    void wrappedLinesStartBelowTheText(String text, int width, String first, String second, float indent) {
        List<IndentedLineWrapper.Line> expected = List.of(new IndentedLineWrapper.Line(Component.literal(first), 0.0F), new IndentedLineWrapper.Line(Component.literal(second), indent));
        assertEquals(describe(expected), describe(IndentedLineWrapper.wrap(Component.literal(text), width, SPLITTER)));
        assertEquals(describe(expected), describe(IndentedLineWrapper.wrap(Component.literal(text), (float)width, MEASURER)));
    }

    @Test
    void wrapsForSmoothFonts() {
        SmoothFont font = TestFonts.font(TestFonts.BASE);
        for (float size : new float[]{8.0F, 20.0F}) {
            float maxWidth = SmoothTextRenderer.getWidth(font, "  - alpha beta", size) + 0.1F;
            float indent = SmoothTextRenderer.getWidth(font, "  - ", size);
            assertTrue(indent > 0.0F);
            assertEquals(List.of("0.0:  - alpha beta", indent + ":gamma", "0.0:end"), describe(IndentedLineWrapper.wrap(Component.literal("  - alpha beta gamma\nend"), maxWidth, font, size)));
        }
    }

    @Test
    void everyLineHasItsOwnIndentation() {
        List<IndentedLineWrapper.Line> lines = IndentedLineWrapper.wrap(Component.literal("Title text\n\n- one two\n  - three four\nend"), 8.0F, MEASURER);
        assertEquals(List.of("0.0:Title", "0.0:text", "0.0:", "0.0:- one", "2.0:two", "0.0:  - thre", "4.0:e", "4.0:four", "0.0:end"), describe(lines));
    }

    @Test
    void formattingCodesDoNotHideTheIndentation() {
        List<IndentedLineWrapper.Line> lines = IndentedLineWrapper.wrap(Component.literal("§c  §l• one two").withStyle(ChatFormatting.BLUE), 8.0F, MEASURER);
        assertEquals(List.of("§c  §c§l• one", "§c§ltwo"), lines.stream().map(line -> ComponentConverter.toLegacyText(line.text())).toList());
        assertEquals(4.0F, lines.get(1).indent());
    }

    @Test
    void onlyBulletsWithASpaceCount() {
        assertEquals(4, IndentedLineWrapper.getIndentLength("    text"));
        assertEquals(6, IndentedLineWrapper.getIndentLength("  ◦   text"));
        assertEquals(2, IndentedLineWrapper.getIndentLength("*\u00A0text"));
        assertEquals(0, IndentedLineWrapper.getIndentLength("-5 degrees"));
        assertEquals(2, IndentedLineWrapper.getIndentLength("  -5 degrees"));
        assertEquals(0, IndentedLineWrapper.getIndentLength("    • "));
        assertEquals(0, IndentedLineWrapper.getIndentLength("•"));
        assertEquals(0, IndentedLineWrapper.getIndentLength(""));
    }

    /** The language of the client converts components when they get measured, and they remember the result. */
    @Test
    void measuringDoesNotHideText() {
        Language language = Language.getInstance();
        Language.inject(new ClientLikeLanguage());
        try {
            for (IndentedLineWrapper.Line line : IndentedLineWrapper.wrap(Component.literal("- one two"), 6.0F, text -> SPLITTER.stringWidth(((Component)text).getVisualOrderText()))) {
                assertEquals(line.text().getString().length(), SPLITTER.stringWidth(line.text().getVisualOrderText()));
            }
        } finally {
            Language.inject(language);
        }
    }

    private static List<String> describe(List<IndentedLineWrapper.Line> lines) {
        return lines.stream().map(line -> line.indent() + ":" + line.text().getString()).toList();
    }

    private static final class ClientLikeLanguage extends Language {

        @Override
        public String getOrDefault(String key, String fallback) {
            return fallback;
        }

        @Override
        public boolean has(String key) {
            return false;
        }

        @Override
        public boolean isDefaultRightToLeft() {
            return false;
        }

        @Override
        public FormattedCharSequence getVisualOrder(FormattedText text) {
            return FormattedBidiReorder.reorder(text, false);
        }

    }

}
