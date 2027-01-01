package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterOption;
import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.testing.LanguageFiles;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks what all events of Persephone have in common. New ones get picked up on their own.
 */
class ClientEventsTest {

    private static final String KEY_PREFIX = "persephone.events.";
    private static Map<String, Map<String, String>> languages;

    @BeforeAll
    static void registerEvents() {
        BuiltInEvents.register();
        languages = LanguageFiles.readAll();
    }

    /**
     * Shows everything at once, one per line, so nobody has to run the test again and again.
     */
    private static void assertNone(@NotNull String problem, @NotNull Collection<String> found) {
        assertTrue(found.isEmpty(), () -> found.size() + " " + problem + ":\n" + String.join("\n", found) + "\n");
    }

    // ---------------------------------------- Definitions ----------------------------------------

    /** Also finds classes that {@link ClientEvents#registerAll()} doesn't know. */
    @Test
    void exactlyTheConstantsAreRegistered() throws Exception {
        Map<EventType<?>, String> constants = new HashMap<>();
        Set<String> mistakes = new TreeSet<>();
        Path directory = Path.of(Objects.requireNonNull(ClientEvents.class.getResource("ClientEvents.class")).toURI()).getParent();
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.filter(file -> file.toString().endsWith(".class")).toList()) {
                Class<?> owner = Class.forName(ClientEvents.class.getPackageName() + "." + file.getFileName().toString().replace(".class", ""));
                for (Field field : owner.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers()) || (field.getType() != EventType.class)) continue;
                    String name = owner.getSimpleName() + "." + field.getName();
                    if (!Modifier.isPublic(field.getModifiers()) || !Modifier.isPublic(owner.getModifiers())) {
                        mistakes.add(name + " isn't public");
                        field.setAccessible(true);
                    }
                    constants.put((EventType<?>)field.get(null), name);
                }
            }
        }
        constants.forEach((event, name) -> {
            if (!BuiltInEvents.getAll().contains(event)) mistakes.add(name + " isn't registered");
        });
        for (EventType<?> event : BuiltInEvents.getAll()) {
            if (!constants.containsKey(event)) mistakes.add(event.getIdentifier() + " has no constant");
        }
        assertNone("mistakes", mistakes);
    }

    @Test
    void identifiersAreUnique() {
        Set<String> identifiers = new HashSet<>();
        for (EventType<?> event : BuiltInEvents.getAll()) {
            assertTrue(identifiers.add(event.getIdentifier()), event.getIdentifier());
            for (String legacyIdentifier : event.getLegacyIdentifiers()) assertTrue(identifiers.add(legacyIdentifier), legacyIdentifier);
        }
    }

    @Test
    void allEventsTellWhereTheyHappenAndWhereTheyBelong() {
        for (EventType<?> event : BuiltInEvents.getAll()) {
            assertFalse(event.getAvailability().contains(Availability.OTHER), event.getIdentifier());
            assertNotSame(Category.OTHER, event.getCategory(), event.getIdentifier());
        }
    }

    /**
     * Variables that multiple events have can share their description, so they have to mean the same everywhere. The ones in {@link SharedVariables} always do that, unless the value can be empty only for some events, because the
     * description has to explain when.
     */
    @Test
    void variablesAreValidAndHaveTheRightKeys() throws IllegalAccessException {
        Map<String, Parameter> sharedVariables = getSharedVariables();
        Set<String> namesInSharedVariables = Set.copyOf(sharedVariables.keySet());
        List<String> mistakes = new ArrayList<>();
        for (EventType<?> event : BuiltInEvents.getAll()) {
            for (Parameter variable : event.getVariables()) {
                String name = variable.getName();
                String where = event.getIdentifier() + ": " + name;
                if (!LocalVariables.isValidName(name)) mistakes.add(where + " has no valid name");
                if ((variable.getExample() != null) && !variable.isValid(variable.getExample())) mistakes.add(where + " has an example that doesn't fit to its type: " + variable.getExample());
                String key = variable.getLocalizationKey();
                if ((KEY_PREFIX + "variables." + name).equals(key)) {
                    Parameter shared = sharedVariables.computeIfAbsent(name, ignored -> variable);
                    if ((shared.getType() != variable.getType()) || !shared.getOptions().equals(variable.getOptions())) mistakes.add(where + " has the same key as a variable with another type or other options");
                } else if (namesInSharedVariables.contains(name) && (sharedVariables.get(name).isOptional() || !variable.isOptional())) {
                    mistakes.add(where + " should use the one from SharedVariables, but has the key " + key);
                } else if (!(KEY_PREFIX + event.getIdentifier() + ".variables." + name).equals(key)) {
                    mistakes.add(where + " has a wrong key: " + key);
                }
            }
        }
        assertNone("mistakes", mistakes);
    }

    @NotNull
    private static Map<String, Parameter> getSharedVariables() throws IllegalAccessException {
        Map<String, Parameter> variables = new HashMap<>();
        for (Field field : SharedVariables.class.getDeclaredFields()) {
            if (field.getType() != Parameter.class) continue;
            Parameter variable = (Parameter)field.get(null);
            assertNull(variables.put(variable.getName(), variable), variable.getName());
        }
        assertFalse(variables.isEmpty());
        return variables;
    }

    // ---------------------------------------- Language Files ----------------------------------------

    @Test
    void textsExistInTheLanguageFile() {
        Map<String, String> texts = languages.get(LanguageFiles.ENGLISH);
        Set<String> missing = new TreeSet<>(getLocalizationKeys());
        missing.removeIf(key -> !texts.getOrDefault(key, "").isBlank());
        assertNone("missing texts", missing);
    }

    @Test
    void languageFileHasNoTextsThatNothingUses() {
        Set<String> unused = new TreeSet<>(languages.get(LanguageFiles.ENGLISH).keySet());
        unused.removeIf(key -> !key.startsWith(KEY_PREFIX));
        unused.removeAll(getLocalizationKeys());
        assertNone("unused texts", unused);
    }

    @Test
    void allLanguagesHaveTheSameTexts() {
        Map<String, Set<String>> keys = new TreeMap<>();
        languages.forEach((language, texts) -> keys.put(language, new TreeSet<>(texts.keySet().stream().filter(key -> key.startsWith(KEY_PREFIX)).toList())));
        Set<String> english = keys.get(LanguageFiles.ENGLISH);
        List<String> differences = new ArrayList<>();
        keys.forEach((language, languageKeys) -> {
            for (String key : english) {
                if (!languageKeys.contains(key)) differences.add(language + " misses " + key);
            }
            for (String key : languageKeys) {
                if (!english.contains(key)) differences.add(language + " shouldn't have " + key);
            }
        });
        assertNone("differences", differences);
    }

    /** User interfaces put the sentence in front of or behind other texts. */
    @Test
    void textsHaveTheRightFormat() {
        List<String> mistakes = new ArrayList<>();
        languages.forEach((language, texts) -> texts.forEach((key, text) -> {
            if (!key.startsWith(KEY_PREFIX)) return;
            if (text.indexOf('§') >= 0) mistakes.add(language + " has formatting codes in " + key);
            if (key.endsWith(".sentence") && text.matches("(?s).*[.。\\n]")) mistakes.add(language + " ends with a dot or a line break in " + key);
        }));
        assertNone("mistakes", mistakes);
    }

    /**
     * @return The keys of all texts that have to exist.
     */
    @NotNull
    private static Set<String> getLocalizationKeys() {
        Set<String> keys = new TreeSet<>();
        for (EventType<?> event : BuiltInEvents.getAll()) {
            for (String text : List.of(".name", ".desc", ".sentence")) keys.add(KEY_PREFIX + event.getIdentifier() + text);
            keys.add(event.getCategory().getLocalizationKey());
            for (Parameter variable : event.getVariables()) {
                keys.add(variable.getLocalizationKey() + ".desc");
                for (ParameterOption option : variable.getOptions()) keys.add(variable.getLocalizationKey() + ".options." + option.value());
                if (variable.getUnit() != null) keys.add(variable.getUnit().getLocalizationKey());
            }
        }
        keys.add(KEY_PREFIX + "problem.unknown_event");
        keys.add(KEY_PREFIX + "problem.unknown_event.with_mod");
        return keys;
    }

}
