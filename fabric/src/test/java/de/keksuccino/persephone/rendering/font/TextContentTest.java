package de.keksuccino.persephone.rendering.font;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TextContentTest {

    private static final TextColor[] NO_DYNAMIC_COLORS = new TextColor[0];
    private static final FontDescription OTHER_FONT = new FontDescription.Resource(Identifier.withDefaultNamespace("alt"));

    @Test
    void readsFormattingCodes() {
        TextContent content = TestFonts.content("§la§cb§rc");
        assertEquals(3, content.length());
        assertEquals(TextContent.BOLD, content.style(0));
        assertEquals(0xFFFF5555, resolveColor(content, 1), "colors turn off bold text");
        assertEquals(0, TextContent.variant(content.style(1)));
        assertEquals(0, content.style(2));
    }

    @Test
    void stylesSurviveTheConversion() {
        Style style = Style.EMPTY.withColor(0x123456).withShadowColor(0x80FF0000).withFont(OTHER_FONT).withBold(true).withItalic(true).withObfuscated(true).withUnderlined(true).withStrikethrough(true);
        TextContent content = read(Component.literal("a").append(Component.literal("b").setStyle(style)), new TextContent(1));
        assertEquals(Style.EMPTY, content.createStyle(0, content.font(0), true));
        assertEquals(style, content.createStyle(1, content.font(1), true));
        assertEquals(style.withUnderlined(null).withStrikethrough(null), content.createStyle(1, content.font(1), false));
    }

    @Test
    void sameLookIsTheSameKey() {
        TextContent content = TestFonts.content("§aHello");
        TextContent copy = content.copy();
        assertEquals(content, copy);
        assertEquals(content.hashCode(), copy.hashCode());
        assertNotEquals(copy, TestFonts.content("§bHello"));
        assertNotEquals(copy, TestFonts.content("§aHello", LayoutOptions.SINGLE_LINE));
        // Reusing the original must not change the copy
        read(Component.literal("other"), content);
        assertEquals(TestFonts.content("§aHello"), copy);
    }

    @Test
    void reusedInstancesForgetFontsAndShadows() {
        TextContent content = new TextContent(1);
        read(Component.literal("abc").withStyle(style -> style.withFont(OTHER_FONT).withShadowColor(-1)), content);
        assertEquals(OTHER_FONT, content.font(2));
        assertEquals(-1, content.shadowColor(2));
        read(Component.literal("abc"), content);
        assertNull(content.font(2));
        assertEquals(TestFonts.content("abc"), content);
        // Characters in front of the first one with a font must not get the old values either
        read(Component.literal("ab").append(Component.literal("c").withStyle(style -> style.withFont(OTHER_FONT))), content);
        assertNull(content.font(0));
        assertEquals(OTHER_FONT, content.font(2));
    }

    @Test
    void shadowsFollowTheRulesOfMinecraft() {
        int normal = TestFonts.content("a").style(0);
        assertEquals(0xFF3F3F3F, TextContent.resolveShadowColor(normal, 0xFFFFFFFF, 0, true));
        assertEquals(0, TextContent.resolveShadowColor(normal, 0xFFFFFFFF, 0, false));
        int ownShadow = read(Component.literal("a").withStyle(style -> style.withShadowColor(0xFF00FF00)), new TextContent(1)).style(0);
        assertEquals(0xFF00FF00, TextContent.resolveShadowColor(ownShadow, 0xFFFFFFFF, 0xFF00FF00, false), "a color in the style always wins");
        assertEquals(0x8000FF00, TextContent.resolveShadowColor(ownShadow, 0x80FFFFFF, 0xFF00FF00, true), "fades out together with the text");
        assertEquals(0, TextContent.resolveShadowColor(ownShadow, 0xFFFFFFFF, Style.NO_SHADOW, true) >>> 24, "styles can also remove the shadow");
    }

    @Test
    void colorsKeepTheTransparencyOfTheText() {
        assertEquals(0x80FF5555, TextContent.resolveColor(TestFonts.content("§ca").style(0), 0x80FFFFFF, NO_DYNAMIC_COLORS));
        assertEquals(0x80123456, TextContent.resolveColor(TestFonts.content("§la").style(0), 0x80123456, NO_DYNAMIC_COLORS));
    }

    private static int resolveColor(TextContent content, int index) {
        return TextContent.resolveColor(content.style(index), 0xFFFFFFFF, NO_DYNAMIC_COLORS);
    }

    private static TextContent read(Component text, TextContent output) {
        text.getVisualOrderText().accept(output.reset(LayoutOptions.MULTILINE, TextOrder.VISUAL));
        return output;
    }

}
