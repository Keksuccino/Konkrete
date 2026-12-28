package de.keksuccino.persephone.placeholder.placeholders;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.ParsedPlaceholder;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks what all placeholders have in common. New ones get picked up on their own.
 */
class PlaceholdersTest {

    private static final String LANGUAGE_FILE = "/assets/persephone/lang/en_us.json";
    private static final Set<String> WITHOUT_DESCRIPTION = Set.of("percentram", "usedram", "maxram");

    private static final List<Placeholder> PLACEHOLDERS = new ArrayList<>();

    @BeforeAll
    static void collectPlaceholders() throws IllegalAccessException {
        for (Class<?> owner : List.of(Placeholders.class, ClientPlaceholders.class)) {
            for (Field field : owner.getFields()) {
                if (Placeholder.class.isAssignableFrom(field.getType())) PLACEHOLDERS.add((Placeholder) field.get(null));
            }
        }
        // Reading values needs the registry, which is the same one for all tests
        for (Placeholder placeholder : PLACEHOLDERS) {
            if (PlaceholderRegistry.getPlaceholder(placeholder.getIdentifier()) == null) PlaceholderRegistry.register(placeholder);
        }
    }

    @Test
    void identifiersAreUnique() {
        // Texts of users would break without one of them
        assertTrue(PLACEHOLDERS.size() >= 80);
        Set<String> identifiers = new HashSet<>();
        for (Placeholder placeholder : PLACEHOLDERS) {
            assertTrue(identifiers.add(placeholder.getIdentifier()), placeholder.getIdentifier());
            for (String alternative : Objects.requireNonNullElse(placeholder.getAlternativeIdentifiers(), List.<String>of())) {
                assertTrue(identifiers.add(alternative), alternative);
            }
        }
    }

    @Test
    void examplesLeadBackToTheSamePlaceholder() {
        for (Placeholder placeholder : PLACEHOLDERS) {
            DeserializedPlaceholderString example = placeholder.getDefaultPlaceholderString();
            List<ParsedPlaceholder> parsed = PlaceholderParser.findPlaceholders("before " + example + " after");
            assertEquals(1, parsed.size(), placeholder.getIdentifier());
            assertSame(PlaceholderRegistry.getPlaceholder(placeholder.getIdentifier()), parsed.getFirst().getPlaceholder());
            assertEquals(example.toString(), parsed.getFirst().placeholderString);
            // Values that are missing in the list of names would be missing here too
            assertEquals(example.values, Objects.requireNonNullElse(parsed.getFirst().getValues(), Map.of()), placeholder.getIdentifier());
        }
    }

    @Test
    void valueNamesAreUnique() {
        for (Placeholder placeholder : PLACEHOLDERS) {
            List<String> names = Objects.requireNonNullElse(placeholder.getValueNames(), List.of());
            assertEquals(names.size(), Set.copyOf(names).size(), placeholder.getIdentifier());
        }
    }

    @Test
    void textsExistInTheLanguageFile() throws IOException {
        JsonObject texts;
        try (InputStream in = PlaceholdersTest.class.getResourceAsStream(LANGUAGE_FILE)) {
            assertNotNull(in, LANGUAGE_FILE);
            texts = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        for (Placeholder placeholder : PLACEHOLDERS) {
            // The language files of mods don't get loaded in tests, so the name is the key itself
            String key = placeholder.getDisplayName();
            assertTrue(key.startsWith("persephone.placeholders."), key);
            assertTrue(texts.has(key), key);
            if (!WITHOUT_DESCRIPTION.contains(placeholder.getIdentifier())) assertTrue(texts.has(key + ".desc"), key + ".desc");
        }
    }

}
