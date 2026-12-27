package de.keksuccino.persephone.text;

import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dialog.Dialogs;
import net.minecraft.util.StringDecomposer;
import net.minecraft.world.entity.EntityTypes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ComponentConverterTest {

    private static final ClickEvent UNSAFE_EVENT = new ClickEvent.OpenFile(Path.of("file.txt"));

    /** The JSON codecs of click events and tooltips need the registries. */
    @BeforeAll
    static void prepareRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void convertsToLegacyText() {
        Component component = Component.literal("a").withStyle(ChatFormatting.RED)
                .append(Component.literal("b").withStyle(ChatFormatting.BOLD))
                .append(Component.literal("c"))
                .append(Component.literal("d").withColor(0x5555FE));
        assertEquals("§ca§c§lb§cc§9d", ComponentConverter.toLegacyText(component));
        assertEquals("a§lb§rc", ComponentConverter.toLegacyText(Component.literal("a").append(Component.literal("b").withStyle(ChatFormatting.BOLD)).append("c")));
        assertEquals("plain", ComponentConverter.toLegacyText(Component.literal("pl").append("ain")));
        assertEquals("", ComponentConverter.toLegacyText(Component.empty()));
    }

    @Test
    void convertsFromLegacyText() {
        assertEquals("§ca§c§lb§r§od", ComponentConverter.toLegacyText(ComponentConverter.fromLegacyText("§Ca§lb§r§od")));
        assertEquals("ab", ComponentConverter.fromLegacyText("§aa§r§§b").getString());
        assertEquals("", ComponentConverter.fromLegacyText("§a§").getString());
        // Like in Minecraft, colors turn off the formatting they would inherit otherwise
        Component parent = Component.empty().withStyle(ChatFormatting.ITALIC).append(ComponentConverter.fromLegacyText("§cx"));
        assertEquals("§cx", ComponentConverter.toLegacyText(parent));
    }

    /** Compares every character and its style with what Minecraft would draw. */
    @Test
    void convertedTextLooksTheSameInMinecraft() {
        SplittableRandom random = new SplittableRandom(9L);
        for (int i = 0; i < 5_000; i++) {
            MutableComponent component = createRandomComponent(random);
            for (int sibling = random.nextInt(4); sibling > 0; sibling--) component.append(createRandomComponent(random).append(createRandomComponent(random)));
            List<String> expected = getVisibleCharacters(component);
            assertEquals(expected, getVisibleCharacters(ComponentConverter.toComponent(component)), component::toString);
            String legacyText = ComponentConverter.toLegacyText(component);
            assertEquals(expected, getVisibleCharacters(Component.literal(legacyText)), component::toString);
            assertEquals(expected, getVisibleCharacters(ComponentConverter.fromLegacyText(legacyText)), component::toString);
            assertEquals(StringDecomposer.getPlainText(component), ComponentConverter.toPlainText(component));
        }
    }

    private static MutableComponent createRandomComponent(SplittableRandom random) {
        Style style = Style.EMPTY;
        for (int formats = random.nextInt(3); formats > 0; formats--) style = style.applyFormat(ChatFormatting.values()[random.nextInt(ChatFormatting.values().length)]);
        return Component.literal(TextGenerator.randomText(random, random.nextInt(6), "§§§§crlnkzab ")).setStyle(style);
    }

    private static List<String> getVisibleCharacters(Component component) {
        List<String> characters = new ArrayList<>();
        StringDecomposer.iterateFormatted(component, Style.EMPTY, (position, style, character) -> characters.add(Character.toString(character) + style.getColor() + style.isBold() + style.isItalic() + style.isUnderlined() + style.isStrikethrough() + style.isObfuscated()));
        return characters;
    }

    @Test
    void handlesSprites() {
        Component component = Component.literal("a").append(Component.object(new AtlasSprite(Identifier.withDefaultNamespace("blocks"), Identifier.withDefaultNamespace("block/stone")))).append("b");
        assertEquals(component.getString(), ComponentConverter.toPlainText(component));
        assertEquals("ab", ComponentConverter.toLegacyText(component));
        assertEquals(component, ComponentConverter.fromJson(ComponentConverter.toJson(component)));
    }

    @Test
    void resultsAreIndependentFromTheOriginalComponent() {
        Component original = Component.literal("a").withStyle(ChatFormatting.RED);
        ComponentConverter.toComponent(original).append("b").withStyle(ChatFormatting.BLUE);
        assertEquals(Component.literal("a").withStyle(ChatFormatting.RED), original);
        assertEquals(original, ComponentConverter.toComponent(original));
    }

    @Test
    void convertsJson() {
        Component component = Component.literal("Hi ").withStyle(style -> style.withColor(0x123456).withClickEvent(new ClickEvent.OpenUrl(URI.create("https://example.com"))))
                .append(Component.translatable("key", "argument").withStyle(ChatFormatting.BOLD));
        assertEquals(component, ComponentConverter.fromJson(ComponentConverter.toJson(component)));
        assertEquals(Component.literal("a"), ComponentConverter.fromJson("\"a\""));
        assertEquals("ab", ComponentConverter.fromJson("[\"a\", {\"text\": \"b\"}]").getString());
        assertNull(ComponentConverter.fromJson("{\"text\": \"a\""));
        assertNull(ComponentConverter.fromJson("{\"unknown\": 1}"));
        assertNull(ComponentConverter.fromJson(""));
    }

    @Test
    void usesTheRegistriesOfTheWorld() {
        HolderLookup.Provider registries = VanillaRegistries.createWorldLookup();
        ClickEvent event = new ClickEvent.ShowDialog(registries.lookupOrThrow(Registries.DIALOG).getOrThrow(Dialogs.SERVER_LINKS));
        Component component = Component.literal("a").withStyle(style -> style.withClickEvent(event));
        String json = ComponentConverter.toJson(component, registries);
        assertTrue(json.contains("\"minecraft:server_links\""), json);
        assertEquals(component, ComponentConverter.fromJson(json, registries));
        assertNull(ComponentConverter.fromJson(json));
    }

    @Test
    void onlyRemovesUnsafeClickEventsFromJson() {
        ClickEvent safeEvent = new ClickEvent.OpenUrl(URI.create("https://example.com"));
        // Without the events, both components have to be exactly the same
        assertEquals(createNestedComponent(null, null, safeEvent), ComponentConverter.fromJson(ComponentConverter.toJson(createNestedComponent(UNSAFE_EVENT, new ClickEvent.OpenUrl(URI.create("file:///secret")), safeEvent))));
    }

    private static Component createNestedComponent(ClickEvent event, ClickEvent otherEvent, ClickEvent safeEvent) {
        Component name = Component.literal("name").withStyle(style -> style.withClickEvent(event));
        Component tooltip = Component.empty().withStyle(style -> style.withClickEvent(otherEvent)).append("tooltip");
        return Component.empty().withStyle(style -> style.withClickEvent(event).withColor(ChatFormatting.RED))
                .append(Component.literal("link").withStyle(style -> style.withClickEvent(safeEvent)))
                .append(Component.translatable("unknown.key", Component.literal("argument").withStyle(style -> style.withClickEvent(otherEvent).withBold(true)), "text"))
                .append(Component.literal("a").withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(tooltip))))
                .append(Component.literal("b").withStyle(style -> style.withHoverEvent(new HoverEvent.ShowEntity(new HoverEvent.EntityTooltipInfo(EntityTypes.PIG, new UUID(1L, 2L), name)))));
    }

    @Test
    void fallsBackToPlainTextIfMinecraftRefusesTheComponent() {
        Component component = Component.literal("a").append(Component.translatable("key", new Object()));
        assertEquals("\"akey\"", ComponentConverter.toJson(component));
    }

    @ParameterizedTest
    @ValueSource(strings = {"plain", "[Server]", "[Server] Hello", "{player}", "{\"unknown\": 1}", "\"quoted\"", " [", "", "12"})
    void keepsNormalText(String text) {
        assertEquals(Component.literal(text), ComponentConverter.fromJsonOrText(text));
    }

    @Test
    void readsJsonIfTheTextIsJson() {
        assertEquals(Component.literal("a").withStyle(ChatFormatting.RED), ComponentConverter.fromJsonOrText(" {\"text\": \"a\", \"color\": \"red\"}\n"));
        assertEquals(Component.literal("a").withStyle(ChatFormatting.RED), ComponentConverter.fromJsonOrText("{text: 'a', color: red}"));
        assertEquals("ab", ComponentConverter.fromJsonOrText("[\"a\", {\"text\": \"b\"}]").getString());
    }

}
