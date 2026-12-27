package de.keksuccino.persephone.text;

import net.minecraft.ChatFormatting;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LineWrapperTest {

    /** Every character has a width of 1. */
    private final StringSplitter splitter = new StringSplitter((character, style) -> 1.0F);

    @Test
    void wrapsAndKeepsStyles() {
        Component text = Component.literal("one ").append(Component.literal("two three").withStyle(ChatFormatting.RED));
        List<Component> lines = LineWrapper.wrap(List.of(text), 8, this.splitter);
        assertEquals(List.of("one two", "three"), lines.stream().map(Component::getString).toList());
        assertEquals(Component.literal("three").withStyle(ChatFormatting.RED), lines.get(1));
    }

    @Test
    void formattingCodesKeepTheirMeaning() {
        List<Component> lines = LineWrapper.wrap(List.of(Component.literal("§lone§r two §ared").withStyle(ChatFormatting.BLUE)), 4, this.splitter);
        assertEquals(List.of("§9§lone", "§9two", "§ared"), lines.stream().map(ComponentConverter::toLegacyText).toList());
    }

    @Test
    void keepsBlankLines() {
        List<Component> lines = LineWrapper.wrap(List.of(Component.literal("a\n\nb\n"), Component.empty(), Component.literal("c")), 8, this.splitter);
        assertEquals(List.of("a", "", "b", "", "", "c"), lines.stream().map(Component::getString).toList());
        assertEquals(List.of(), LineWrapper.wrap(List.of(), 8, this.splitter));
    }

}
