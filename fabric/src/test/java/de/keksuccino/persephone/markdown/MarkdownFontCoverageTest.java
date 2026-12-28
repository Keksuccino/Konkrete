package de.keksuccino.persephone.markdown;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownFontCoverageTest {

    static final String ASCII = " !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~";

    @NotNull
    static MarkdownFontCoverage withCharacters(@NotNull String characters) {
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        JsonArray rows = new JsonArray();
        rows.add(characters);
        provider.add("chars", rows);
        JsonArray providers = new JsonArray();
        providers.add(provider);
        JsonObject definition = new JsonObject();
        definition.add("providers", providers);
        return MarkdownFontCoverage.fromDefinitions(List.of(definition));
    }

    private static MarkdownFontCoverage of(String... definitions) {
        return MarkdownFontCoverage.fromDefinitions(Stream.of(definitions).map(definition -> JsonParser.parseString(definition).getAsJsonObject()).toList());
    }

    @Test
    void combinesTheCharactersOfAllResourcePacks() {
        MarkdownFontCoverage coverage = of("{'providers': [{'type': 'bitmap', 'chars': ['ab', 'c\u0000']}, {'type': 'minecraft:space', 'advances': {' ': 4}}]}", "{'providers': [{'type': 'minecraft:bitmap', 'chars': ['🙂']}]}");
        assertTrue(coverage.hasAll("abc 🙂"));
        assertFalse(coverage.has('d'));
        assertFalse(coverage.has(0));
        assertFalse(of("{}").has('a'));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{'providers': [{'type': 'ttf', 'file': 'a.ttf'}]}", "{'providers': [{'type': 'reference', 'id': 'a:b'}, {'type': 'bitmap', 'chars': ['a']}]}", "{'providers': [{'type': 'bitmap'}]}", "{'providers': 5}"})
    void unknownFontsHaveEveryCharacter(String definition) {
        assertTrue(of(definition).has('字'));
    }

    /**
     * Minecraft calculates the width of a character from its last column with a pixel that isn't fully transparent.
     */
    @Test
    void bundledCodeFontHasAllOfAsciiInTheSameWidth() throws IOException {
        JsonObject definition;
        try (InputStream in = open("font/markdown_code.json")) {
            definition = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        assertTrue(MarkdownFontCoverage.fromDefinitions(List.of(definition)).hasAll(ASCII));
        JsonObject provider = definition.getAsJsonArray("providers").get(0).getAsJsonObject();
        BufferedImage image;
        try (InputStream in = open("textures/" + provider.get("file").getAsString().replace("persephone:", ""))) {
            image = ImageIO.read(in);
        }
        JsonArray rows = provider.getAsJsonArray("chars");
        int cellHeight = image.getHeight() / rows.size();
        for (int row = 0; row < rows.size(); row++) {
            String characters = rows.get(row).getAsString();
            int cellWidth = image.getWidth() / characters.length();
            for (int i = 0; i < characters.length(); i++) {
                char character = characters.charAt(i);
                if ((character == ' ') || (character == 0)) continue;
                assertEquals(5, getGlyphWidth(image, i * cellWidth, row * cellHeight, cellWidth, cellHeight), "Width of " + character);
            }
        }
    }

    private static int getGlyphWidth(BufferedImage image, int cellX, int cellY, int cellWidth, int cellHeight) {
        for (int x = cellWidth - 1; x >= 0; x--) {
            for (int y = 0; y < cellHeight; y++) {
                if ((image.getRGB(cellX + x, cellY + y) >>> 24) != 0) return x + 1;
            }
        }
        return 0;
    }

    private static InputStream open(String path) {
        return Objects.requireNonNull(MarkdownFontCoverageTest.class.getResourceAsStream("/assets/persephone/" + path), path);
    }

}
