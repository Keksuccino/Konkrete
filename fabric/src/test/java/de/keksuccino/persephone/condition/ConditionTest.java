package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.ParameterSentence;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.testing.TestTranslations;
import de.keksuccino.persephone.threading.MainThread;
import net.minecraft.locale.Language;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class ConditionTest {

    private final Language originalLanguage = Language.getInstance();

    @AfterEach
    void resetLanguage() {
        Language.inject(this.originalLanguage);
    }

    private static Condition create() {
        return SimpleCondition.builder("persephone_test_texts", Availability.WORLD, (values, context) -> true).parameter("item", "stone").localizationKey("test").build();
    }

    private static String format(Condition condition, boolean negated) {
        ConditionInstance instance = ConditionInstance.createDefault(condition);
        return condition.getSentence(negated).format(ConditionRegistry.getParameters(condition), instance.getValues());
    }

    // ---------------------------------------- Texts ----------------------------------------

    @Test
    void sentencesComeFromTheLanguageFile() {
        TestTranslations.useTranslations(Map.of("test.sentence", "Has {item}", "test.negated_sentence", "Has [no] {item}"));
        assertEquals("Has stone", format(create(), false));
        assertEquals("Has no stone", format(create(), true));
        assertTrue(create().getSentence(true).getParts().contains(new ParameterSentence.Text("no", true)));
    }

    @Test
    void missingNegatedSentencesPutANotInFront() {
        TestTranslations.useTranslations(Map.of("test.sentence", "Has {item}", "persephone.conditions.negated_sentence", "[Nope:] "));
        assertEquals("Nope: Has stone", format(create(), true));
    }

    @Test
    void missingSentencesUseTheNameAndTheParameters() {
        TestTranslations.useTranslations(Map.of("test.name", "Name"));
        assertTrue(format(create(), false).startsWith("Name"));
        assertTrue(format(create(), false).endsWith("stone"));
        assertTrue(format(create(), true).endsWith(format(create(), false)));
        assertNotEquals(format(create(), false), format(create(), true));
    }

    @Test
    void instancesShowTheirValues() {
        ConditionInstance known = ConditionInstance.of(TestConditions.RESULT, "result", "true", "key", "some value");
        assertTrue(known.getDisplayText().contains("some value"));
        assertNotEquals(known.getDisplayText(), known.negate().getDisplayText());
        assertTrue(TestConditions.unknown().getDisplayText().contains(TestConditions.unknown().getConditionIdentifier()));
    }

    // ---------------------------------------- Registry ----------------------------------------

    @Test
    void conditionsHaveToWorkSomewhere() {
        Condition condition = SimpleCondition.builder("persephone_test_nowhere", List.of(), (values, context) -> true).build();
        assertThrows(IllegalArgumentException.class, () -> ConditionRegistry.register(TestConditions.MOD_ID, condition));
        assertNull(ConditionRegistry.getCondition("persephone_test_nowhere"));
    }

    @Test
    void skipListenersHearAboutEveryConditionOnce() {
        AtomicInteger calls = new AtomicInteger();
        Condition condition = SimpleCondition.builder("persephone_test_skipped", Availability.EVERYWHERE, (values, context) -> true).clientOnly().build();
        ConditionRegistry.register(TestConditions.MOD_ID, condition);
        Consumer<Condition> listener = skipped -> {
            if (skipped == condition) calls.incrementAndGet();
        };
        ConditionRegistry.addSkipListener(listener);
        MainThread.setSide(new MainThread.Side(false, () -> true));
        try {
            assertFalse(ConditionInstance.of("persephone_test_skipped").isMet());
            assertFalse(ConditionInstance.of("persephone_test_skipped").isMet());
        } finally {
            MainThread.setSide(null);
            ConditionRegistry.removeSkipListener(listener);
        }
        assertEquals(1, calls.get());
    }

}
