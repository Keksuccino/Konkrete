package de.keksuccino.persephone.text;

import net.minecraft.ChatFormatting;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FormattingCodesTest {

    @Test
    void knowsTheSameCodesAsMinecraft() {
        assertEquals(ChatFormatting.PREFIX_CODE, FormattingCodes.PREFIX);
        for (char code = 0; code < 0x250; code++) {
            boolean expected = ChatFormatting.getByCode(code) != null;
            assertEquals(expected, FormattingCodes.isCodeAt("x§" + code, 1), "§" + code);
            assertEquals(expected && !Character.isUpperCase(code), FormattingCodes.isCodeAt("&" + code, 0, '&'), "&" + code);
        }
        assertFalse(FormattingCodes.isCodeAt("§", 0));
        assertFalse(FormattingCodes.isCodeAt("§a", 1));
        assertFalse(FormattingCodes.isCodeAt("§a", -1));
        assertFalse(FormattingCodes.isCodeAt("&a", 0));
    }

    @Test
    void removesCodes() {
        assertEquals("Hello§ §z §§World", FormattingCodes.removeCodes("§aHe§Lllo§ §z §§§rWorld"));
        assertEquals("rock&Roll", FormattingCodes.removeCodes("&arock&Roll&r", '&'));
        // Minecraft skips the character after a prefix, so this is an unknown code and a normal "b"
        assertFalse(FormattingCodes.containsCodes("a§§b"));
        assertEquals("§§b", FormattingCodes.toAmpersands("§§b"));
        // Removing codes never creates new ones
        assertEquals("Hi", FormattingCodes.removeCodes("&&aaHi", '&'));
        assertEquals("&x", FormattingCodes.removeCodes("&&&aax", '&'));
        assertTrue(FormattingCodes.containsCodes("a§§§b"));
        assertFalse(FormattingCodes.containsCodes("§ &a"));
        String text = new String("a § b");
        assertSame(text, FormattingCodes.removeCodes(text));
    }

    @Test
    void convertsOnlyRealCodes() {
        assertEquals("§aHello §lWorld & R&B &§r&", FormattingCodes.fromAmpersands("&aHello &lWorld & R&B &&r&"));
        assertEquals("&aHello &l§z§", FormattingCodes.toAmpersands("§aHello §L§z§"));
        String text = new String("a & b");
        assertSame(text, FormattingCodes.fromAmpersands(text));
    }

    @Test
    void prefixesAreNoRegularExpressions() {
        assertEquals("$a$ $x", FormattingCodes.convertCodes("$$a$ $x", "$$", "$"));
        assertEquals("\\1c", FormattingCodes.convertCodes("?1c", "?", "\\"));
        assertEquals("ab", FormattingCodes.convertCodes("&ab", "&", ""));
        assertEquals("§a§1x", FormattingCodes.convertCodes("a1x", "", "§"));
    }

}
