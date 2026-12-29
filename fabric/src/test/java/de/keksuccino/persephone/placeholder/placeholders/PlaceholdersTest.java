package de.keksuccino.persephone.placeholder.placeholders;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterOption;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.ParsedPlaceholder;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.PlaceholderProblem;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import de.keksuccino.persephone.placeholder.TestPlaceholders;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Field;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks what all placeholders have in common. New ones get picked up on their own.
 */
class PlaceholdersTest {

    private static final String KEY_PREFIX = "persephone.placeholders.";
    private static final String ENGLISH = "en_us";
    /** They need a game directory, a file, a link or some time for their value. */
    private static final Set<String> WITHOUT_VALUE_IN_TESTS = Set.of("total_mods", "absolute_path", "file_text", "file_size", "file_md5", "web_text", "cpu_info");

    @BeforeAll
    static void registerPlaceholders() {
        BuiltInPlaceholders.register();
        TestPlaceholders.setMainThread(Thread.currentThread());
    }

    @AfterAll
    static void restoreGlobalState() {
        TestPlaceholders.setMainThread(null);
    }

    // ---------------------------------------- Definitions ----------------------------------------

    @Test
    void allConstantsAreRegistered() throws IllegalAccessException {
        for (Class<?> owner : List.of(Placeholders.class, ClientPlaceholders.class)) {
            for (Field field : owner.getFields()) {
                if (Placeholder.class.isAssignableFrom(field.getType())) assertTrue(BuiltInPlaceholders.getAll().contains((Placeholder) field.get(null)), field.getName());
            }
        }
    }

    @Test
    void identifiersAreUnique() {
        // Texts of users would break without one of them
        assertTrue(BuiltInPlaceholders.getAll().size() >= 160);
        Set<String> identifiers = new HashSet<>();
        for (Placeholder placeholder : BuiltInPlaceholders.getAll()) {
            assertTrue(identifiers.add(placeholder.getIdentifier()), placeholder.getIdentifier());
            for (String legacyIdentifier : placeholder.getLegacyIdentifiers()) assertTrue(identifiers.add(legacyIdentifier), legacyIdentifier);
        }
    }

    @Test
    void allPlaceholdersTellWhereTheyWork() {
        for (Placeholder placeholder : BuiltInPlaceholders.getAll()) {
            assertFalse(placeholder.getAvailability().isEmpty(), placeholder.getIdentifier());
            assertFalse(placeholder.getAvailability().contains(PlaceholderAvailability.OTHER), placeholder.getIdentifier());
        }
    }

    // ---------------------------------------- Default Texts ----------------------------------------

    @Test
    void defaultsLeadBackToTheSamePlaceholder() {
        for (Placeholder placeholder : BuiltInPlaceholders.getAll()) {
            DeserializedPlaceholderString text = placeholder.getDefaultPlaceholderString();
            List<ParsedPlaceholder> parsed = PlaceholderParser.findPlaceholders("before " + text + " after");
            assertEquals(1, parsed.size(), placeholder.getIdentifier());
            assertSame(placeholder, parsed.getFirst().getPlaceholder());
            assertEquals(text.toString(), parsed.getFirst().placeholderString);
            assertEquals(text.params, parsed.getFirst().getParameters(), placeholder.getIdentifier());
        }
    }

    /**
     * Parameters without a value that always works, like the address of a server, are the only ones that users still have to fill in.
     */
    @Test
    void defaultsOnlyLackValuesThatNobodyCanKnow() {
        for (Placeholder placeholder : BuiltInPlaceholders.getAll()) {
            for (PlaceholderProblem problem : PlaceholderParser.findProblems(placeholder.getDefaultPlaceholderString().toString())) {
                assertEquals(PlaceholderProblem.Type.MISSING_PARAMETER, problem.type(), placeholder.getIdentifier());
                assertEquals("", PlaceholderRegistry.getParameters(placeholder).get(problem.parameterName()).getDefaultValue(), placeholder.getIdentifier());
            }
        }
    }

    @Test
    void defaultsReturnSomethingRightAway() {
        for (Placeholder placeholder : BuiltInPlaceholders.getAll()) {
            if (placeholder.isClientOnly() || WITHOUT_VALUE_IN_TESTS.contains(placeholder.getIdentifier())) continue;
            String text = placeholder.getDefaultPlaceholderString().toString();
            String result = PlaceholderParser.replacePlaceholders(text);
            assertNotEquals(text, result);
            assertFalse(result.isBlank(), placeholder.getIdentifier());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "json | Hello",
            "split_text | som",
            "crop_text | some text",
            "trim_text | some text",
            "replace_text | Hello Minecraft! This is a test.",
            "switch_case | first case",
            "base64_encode | dGV4dA==",
            "base64_decode | text",
            "uppercase_text | HELLO WORLD",
            "snake_case_text | hello_world",
            "text_character_count | 24",
            "calc | -7.0",
            "max_num | 15",
            "min_num | 10",
            "abs_num | 10",
            "neg_num | -10",
            "math_round | 3",
            "math_sign | -1",
            "number_base_convert | 1000011"
    })
    void defaultsShowWhatThePlaceholderDoes(String id, String expected) {
        assertEquals(expected, PlaceholderParser.replacePlaceholders(PlaceholderRegistry.getPlaceholder(id).getDefaultPlaceholderString().toString()));
    }

    @Test
    void defaultsOfListsReturnOneOfTheirEntries() {
        assertTrue(Set.of("Hello!", "Welcome back!").contains(PlaceholderParser.replacePlaceholders(Placeholders.RANDOM_TEXT.getDefaultPlaceholderString().toString())));
        String translation = PlaceholderParser.replacePlaceholders(Placeholders.LOCALIZATION.getDefaultPlaceholderString().toString());
        assertNotEquals(Placeholders.LOCALIZATION.getDefaultPlaceholderString().params.get("key"), translation);
    }

    // ---------------------------------------- Language Files ----------------------------------------

    @Test
    void textsExistInTheLanguageFile() throws IOException, URISyntaxException {
        Map<String, String> texts = readLanguageFiles().get(ENGLISH);
        Set<String> missing = new TreeSet<>();
        Set<String> withFormattingCodes = new TreeSet<>();
        for (String key : getLocalizationKeys()) {
            String text = texts.get(key);
            if ((text == null) || text.isBlank()) {
                missing.add(key);
            } else if (text.indexOf('§') >= 0) {
                withFormattingCodes.add(key);
            }
        }
        assertEquals(Set.of(), missing);
        assertEquals(Set.of(), withFormattingCodes);
    }

    @Test
    void languageFileHasNoTextsThatNothingUses() throws IOException, URISyntaxException {
        Set<String> used = getLocalizationKeys();
        for (Placeholder placeholder : BuiltInPlaceholders.getAll()) {
            // The only text that doesn't have to exist
            for (Parameter parameter : placeholder.getParameters()) used.add(parameter.getLocalizationKey() + ".empty");
        }
        Set<String> unused = new TreeSet<>();
        for (String key : readLanguageFiles().get(ENGLISH).keySet()) {
            if (key.startsWith(KEY_PREFIX) && !key.startsWith(KEY_PREFIX + "error.") && !used.contains(key)) unused.add(key);
        }
        assertEquals(Set.of(), unused);
    }

    @Test
    void allLanguagesHaveTheSameTexts() throws IOException, URISyntaxException {
        Map<String, Map<String, String>> languages = readLanguageFiles();
        assertTrue(languages.size() >= 14);
        Set<String> english = languages.get(ENGLISH).keySet();
        languages.forEach((language, texts) -> {
            Set<String> missing = new TreeSet<>(english);
            missing.removeAll(texts.keySet());
            Set<String> tooMany = new TreeSet<>(texts.keySet());
            tooMany.removeAll(english);
            assertTrue(missing.isEmpty() && tooMany.isEmpty(), () -> language + " has " + missing.size() + " missing texts: " + missing + ", and " + tooMany.size() + " too many: " + tooMany);
        });
    }

    /**
     * @return The keys of all texts that have to exist.
     */
    @NotNull
    private static Set<String> getLocalizationKeys() {
        Set<String> keys = new TreeSet<>();
        for (Placeholder placeholder : BuiltInPlaceholders.getAll()) {
            keys.add(KEY_PREFIX + placeholder.getIdentifier() + ".name");
            keys.add(KEY_PREFIX + placeholder.getIdentifier() + ".desc");
            keys.add(placeholder.getCategory().getLocalizationKey());
            for (Parameter parameter : placeholder.getParameters()) {
                String key = Objects.requireNonNull(parameter.getLocalizationKey(), parameter.getName());
                keys.add(key + ".name");
                keys.add(key + ".desc");
                for (ParameterOption option : parameter.getOptions()) keys.add(key + ".options." + option.value());
                if (parameter.getUnit() != null) keys.add(parameter.getUnit().getLocalizationKey());
            }
        }
        for (PlaceholderAvailability availability : PlaceholderAvailability.values()) {
            keys.add(KEY_PREFIX + "availability." + availability.name().toLowerCase(Locale.ROOT) + ".name");
            keys.add(KEY_PREFIX + "availability." + availability.name().toLowerCase(Locale.ROOT) + ".desc");
        }
        for (PlaceholderProblem.Type type : PlaceholderProblem.Type.values()) keys.add(KEY_PREFIX + "problem." + type.name().toLowerCase(Locale.ROOT));
        return keys;
    }

    /**
     * @return The texts of all languages, by the name of the file without its ending.
     */
    @NotNull
    private static Map<String, Map<String, String>> readLanguageFiles() throws IOException, URISyntaxException {
        Path directory = Path.of(PlaceholdersTest.class.getResource("/assets/persephone/lang/" + ENGLISH + ".json").toURI()).getParent();
        Map<String, Map<String, String>> languages = new TreeMap<>();
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.filter(file -> file.toString().endsWith(".json")).toList()) {
                Map<String, String> texts = new TreeMap<>();
                try (Reader reader = Files.newBufferedReader(file)) {
                    JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                    for (String key : json.keySet()) texts.put(key, json.get(key).getAsString());
                }
                languages.put(file.getFileName().toString().replace(".json", ""), texts);
            }
        }
        return languages;
    }

}
