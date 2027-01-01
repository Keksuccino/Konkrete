package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.condition.Condition;
import de.keksuccino.persephone.condition.ConditionGroup;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.condition.ConditionProblem;
import de.keksuccino.persephone.condition.ConditionRegistry;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterOption;
import de.keksuccino.persephone.parameter.ParameterSentence;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.testing.LanguageFiles;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks what all conditions have in common. New ones get picked up on their own.
 */
class ConditionsTest {

    private static final String KEY_PREFIX = "persephone.conditions.";
    private static Map<String, Map<String, String>> languages;

    @BeforeAll
    static void registerConditions() {
        BuiltInConditions.register();
        languages = LanguageFiles.readAll();
    }

    // ---------------------------------------- Definitions ----------------------------------------

    @Test
    void identifiersAreUnique() {
        Set<String> identifiers = new HashSet<>();
        for (Condition condition : BuiltInConditions.getAll()) {
            assertTrue(identifiers.add(condition.getIdentifier()), condition.getIdentifier());
            for (String legacyIdentifier : condition.getLegacyIdentifiers()) assertTrue(identifiers.add(legacyIdentifier), legacyIdentifier);
        }
    }

    @Test
    void allConditionsTellWhereTheyWork() {
        for (Condition condition : BuiltInConditions.getAll()) assertFalse(condition.getAvailability().contains(Availability.OTHER), condition.getIdentifier());
    }

    /**
     * Parameters without a value that always works, like the address of a server, are the only ones that users still have to fill in.
     */
    @Test
    void defaultValuesAreValid() {
        for (Condition condition : BuiltInConditions.getAll()) {
            for (ConditionProblem problem : ConditionInstance.createDefault(condition).findProblems()) {
                assertEquals(ConditionProblem.Type.MISSING_PARAMETER, problem.type(), condition.getIdentifier());
                Parameter parameter = ConditionRegistry.getParameters(condition).get(Objects.requireNonNull(problem.parameterName()));
                assertEquals("", Objects.requireNonNull(parameter).getDefaultValue(), condition.getIdentifier());
            }
        }
    }

    // ---------------------------------------- Language Files ----------------------------------------

    @Test
    void textsExistInTheLanguageFile() {
        Map<String, String> texts = languages.get(LanguageFiles.ENGLISH);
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
    void languageFileHasNoTextsThatNothingUses() {
        Set<String> used = getLocalizationKeys();
        for (Condition condition : BuiltInConditions.getAll()) {
            // The only text that doesn't have to exist
            for (Parameter parameter : condition.getParameters()) used.add(parameter.getLocalizationKey() + ".empty");
        }
        Set<String> unused = new TreeSet<>();
        for (String key : languages.get(LanguageFiles.ENGLISH).keySet()) {
            if (key.startsWith(KEY_PREFIX) && !used.contains(key)) unused.add(key);
        }
        assertEquals(Set.of(), unused);
    }

    /**
     * Languages without a sentence are no problem here, because PlaceholdersTest already finds all missing texts.
     */
    @Test
    void sentencesFitToTheirConditionInAllLanguages() {
        List<String> mistakes = new ArrayList<>();
        languages.forEach((language, texts) -> {
            for (Condition condition : BuiltInConditions.getAll()) {
                String key = KEY_PREFIX + condition.getIdentifier();
                String where = language + ": " + condition.getIdentifier();
                ParameterSentence sentence = ParameterSentence.parse(texts.getOrDefault(key + ".sentence", ""));
                ParameterSentence negated = ParameterSentence.parse(texts.getOrDefault(key + ".negated_sentence", ""));
                for (ParameterSentence checked : List.of(sentence, negated)) {
                    List<String> unknownNames = checked.findUnknownNames(ConditionRegistry.getParameters(condition));
                    if (!unknownNames.isEmpty()) mistakes.add(where + " uses parameters that don't exist: " + unknownNames);
                }
                if (!Set.copyOf(sentence.getParameterNames()).equals(Set.copyOf(negated.getParameterNames()))) mistakes.add(where + " has other parameters in the negated sentence");
                if (hasHighlight(sentence)) mistakes.add(where + " looks negated in the normal sentence");
                if (!negated.getParts().isEmpty() && !hasHighlight(negated)) mistakes.add(where + " has no words in brackets in the negated sentence");
            }
        });
        assertEquals(List.of(), mistakes);
    }

    private static boolean hasHighlight(@NotNull ParameterSentence sentence) {
        return sentence.getParts().stream().anyMatch(part -> (part instanceof ParameterSentence.Text text) && text.highlighted());
    }

    /**
     * @return The keys of all texts that have to exist.
     */
    @NotNull
    private static Set<String> getLocalizationKeys() {
        Set<String> keys = new TreeSet<>();
        for (Condition condition : BuiltInConditions.getAll()) {
            for (String text : List.of(".name", ".desc", ".sentence", ".negated_sentence")) keys.add(KEY_PREFIX + condition.getIdentifier() + text);
            keys.add(condition.getCategory().getLocalizationKey());
            for (Parameter parameter : condition.getParameters()) {
                String key = Objects.requireNonNull(parameter.getLocalizationKey(), parameter.getName());
                keys.add(key + ".name");
                keys.add(key + ".desc");
                for (ParameterOption option : parameter.getOptions()) keys.add(key + ".options." + option.value());
                if (parameter.getUnit() != null) keys.add(parameter.getUnit().getLocalizationKey());
            }
        }
        keys.add(KEY_PREFIX + "negated_sentence");
        for (ConditionGroup.Mode mode : ConditionGroup.Mode.values()) {
            keys.add(KEY_PREFIX + "group_mode." + mode.getIdentifier() + ".name");
            keys.add(KEY_PREFIX + "group_mode." + mode.getIdentifier() + ".desc");
        }
        for (ConditionProblem.Type type : ConditionProblem.Type.values()) {
            // These show the text of the placeholder problem
            if (type != ConditionProblem.Type.PLACEHOLDER) keys.add(KEY_PREFIX + "problem." + type.name().toLowerCase(Locale.ROOT));
        }
        keys.add(KEY_PREFIX + "problem.unknown_condition.with_mod");
        return keys;
    }

}
