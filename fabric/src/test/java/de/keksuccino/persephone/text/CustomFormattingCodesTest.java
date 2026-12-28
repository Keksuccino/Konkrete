package de.keksuccino.persephone.text;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The hook in Minecraft's own text code only exists in the game, so this covers everything around it. */
class CustomFormattingCodesTest {

    private static final Identifier ORANGE = Identifier.fromNamespaceAndPath("test", "orange");
    private static final Identifier BIG = Identifier.fromNamespaceAndPath("test", "big");

    @AfterEach
    void removeCodes() {
        CustomFormattingCodes.unregister(ORANGE);
        CustomFormattingCodes.unregister(BIG);
    }

    @Test
    void colorsWorkLikeTheOnesOfMinecraft() {
        assertTrue(CustomFormattingCodes.registerColor(ORANGE, 'Z', 0xFF8800));
        ClickEvent event = new ClickEvent.CopyToClipboard("a");
        Style style = CustomFormattingCodes.apply('z', Style.EMPTY.withBold(true).withItalic(true).withColor(ChatFormatting.RED).withClickEvent(event));
        assertEquals(Style.EMPTY.applyLegacyFormat(ChatFormatting.WHITE).withColor(0xFF8800).withClickEvent(event), style);
        assertEquals(style, CustomFormattingCodes.apply('Z', style));
        assertSame(style, CustomFormattingCodes.apply('y', style));
        assertEquals('z', CustomFormattingCodes.get('Z').character());
        assertNull(CustomFormattingCodes.get('a'));
    }

    @Test
    void theFirstModKeepsTheCharacter() {
        assertTrue(CustomFormattingCodes.registerColor(ORANGE, 'z', 1));
        assertFalse(CustomFormattingCodes.registerColor(BIG, 'Z', 2));
        assertEquals(ORANGE, CustomFormattingCodes.get('z').id());
        CustomFormattingCodes.unregister(ORANGE);
        assertNull(CustomFormattingCodes.get('z'));
        assertTrue(CustomFormattingCodes.registerColor(BIG, 'z', 2));
        assertEquals(BIG, CustomFormattingCodes.get('z').id());
    }

    @Test
    void theSameIdReplacesItsCode() {
        CustomFormattingCodes.registerColor(ORANGE, 'z', 1);
        CustomFormattingCodes.registerColor(BIG, 'y', 2);
        assertTrue(CustomFormattingCodes.registerColor(ORANGE, 'x', 3));
        assertNull(CustomFormattingCodes.get('z'));
        assertEquals(3, CustomFormattingCodes.apply('x', Style.EMPTY).getColor().getValue());
        // A failed try keeps the old code
        assertFalse(CustomFormattingCodes.registerColor(ORANGE, 'y', 4));
        assertEquals(3, CustomFormattingCodes.apply('x', Style.EMPTY).getColor().getValue());
    }

    @ParameterizedTest
    @ValueSource(chars = {'a', 'A', '0', 'r', '§', ' ', '\n', '\uD83D'})
    void someCharactersAreNotAllowed(char character) {
        assertThrows(IllegalArgumentException.class, () -> CustomFormattingCodes.registerColor(ORANGE, character, 1));
    }

    @Test
    void otherTextClassesKnowTheCodes() {
        CustomFormattingCodes.registerColor(ORANGE, 'z', 0xFFAA00);
        CustomFormattingCodes.register(BIG, 'y', style -> style.withBold(true));
        assertEquals("ab §§z", FormattingCodes.removeCodes("§za§Yb §§z"));
        assertTrue(FormattingCodes.containsCodes("§z"));
        assertEquals("§zHI §yYOU", TextCase.UPPER.convert("§zhi §yyou"));
        assertEquals("§6a§6§lb§rc", ComponentConverter.toLegacyText(ComponentConverter.fromLegacyText("§l§za§yb§rc")));
        assertEquals(List.of("§6a", "§6b"), TextLines.splitLines(Component.literal("§za\nb")).stream().map(ComponentConverter::toLegacyText).toList());
    }

    @Test
    void codesNeverWorkAfterAmpersands() {
        CustomFormattingCodes.registerColor(ORANGE, 'z', 1);
        assertEquals("&za §ab", FormattingCodes.fromAmpersands("&za &ab"));
        assertEquals("&za", FormattingCodes.removeCodes("&za", '&'));
        // Converting it wouldn't work in the other direction
        assertEquals("§za &ab", FormattingCodes.toAmpersands("§za §ab"));
    }

}
