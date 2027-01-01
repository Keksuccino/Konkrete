package de.keksuccino.persephone.parameter;

import de.keksuccino.persephone.parameter.ParameterSentence.Part;
import de.keksuccino.persephone.parameter.ParameterSentence.Slot;
import de.keksuccino.persephone.parameter.ParameterSentence.Text;
import de.keksuccino.persephone.testing.TestTranslations;
import net.minecraft.locale.Language;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ParameterSentenceTest {

    private static final Parameter SPEED = Parameter.builder("speed", ParameterType.DECIMAL).legacyNames("old_speed").displayScale(100.0D).defaultValue("0.5").localizationKey("test.speed").build();
    private static final Parameter MODE = Parameter.builder("mode", ParameterType.CHOICE).options("slow", "fast").defaultValue("slow").build();
    private static final Parameter SECRET = Parameter.builder("secret", ParameterType.TEXT).typeWhen("mode", "fast", ParameterType.INTEGER).hidden().build();
    private static final ParameterList PARAMETERS = ParameterList.of(List.of(SPEED, MODE, SECRET));

    @Test
    void findsSlotsAndHighlightedWords() {
        assertParts("{biome} is [not] the biome of {some Name:1}", slot("biome"), text(" is "), highlighted("not"), text(" the biome of "), slot("some Name:1"));
        assertParts("{a}{b}", slot("a"), slot("b"));
        assertParts("just text", text("just text"));
        assertParts("");
        // Slots in brackets stay normal slots, and their names can have brackets in them
        assertParts("[not {a} or ]b", highlighted("not "), slot("a"), highlighted(" or "), text("b"));
        assertParts("[{a]b}c]", slot("a]b"), highlighted("c"));
        assertParts("[a][b]", highlighted("ab"));
        assertThrows(UnsupportedOperationException.class, () -> ParameterSentence.parse("a").getParts().clear());
    }

    @Test
    void backslashesKeepBracesAndBrackets() {
        assertParts("\\{a\\} \\[b\\] \\\\{c}", text("{a} [b] \\"), slot("c"));
        assertParts("[a\\]b\\[c]", highlighted("a]b[c"));
        // All others are normal ones, for example in paths
        assertParts("C:\\a\\", text("C:\\a\\"));
        assertParts("{a\\}", slot("a\\"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "}", "{}", "a {b", "a b} c", "[", "]", "[]", "a [b", "a] b", "[ {"})
    void brokenSyntaxStaysNormalText(String sentence) {
        assertParts(sentence, text(sentence));
    }

    @Test
    void mistakesDoNotBreakTheRestOfTheSentence() {
        assertParts("{a {b} c", text("{a "), slot("b"), text(" c"));
        assertParts("[a [b] c", text("[a "), highlighted("b"), text(" c"));
        assertParts("[a {b] c", highlighted("a {b"), text(" c"));
        assertParts("{}[]{a}", text("{}[]"), slot("a"));
    }

    @Test
    void survivesAllTexts() {
        String[] tokens = {"{", "}", "[", "]", "\\", "a", " "};
        Random random = new Random(26L);
        for (int i = 0; i < 5000; i++) {
            StringBuilder text = new StringBuilder();
            for (int length = random.nextInt(12); length > 0; length--) text.append(tokens[random.nextInt(tokens.length)]);
            List<Part> parts = ParameterSentence.parse(text.toString()).getParts();
            for (int part = 0; part < parts.size(); part++) {
                if (!(parts.get(part) instanceof Text(String words, boolean highlighted))) continue;
                assertNotEquals("", words, () -> "Empty text in " + text);
                if ((part > 0) && (parts.get(part - 1) instanceof Text previous)) assertNotEquals(previous.highlighted(), highlighted, () -> "Texts that belong together in " + text);
            }
        }
    }

    @Test
    void createsSimpleSentences() {
        assertEquals(List.of(text("[Name] {x}: "), slot("speed"), text(", "), slot("mode")), ParameterSentence.of("[Name] {x}", PARAMETERS).getParts());
        assertEquals(List.of(text("Name")), ParameterSentence.of("Name", ParameterList.EMPTY).getParts());
        assertEquals(List.of(text("Name")), ParameterSentence.of("Name", ParameterList.of(List.of(Parameter.builder("hidden", ParameterType.TEXT).hidden().build()))).getParts());
    }

    @Test
    void prefixesStandInFront() {
        ParameterSentence sentence = ParameterSentence.parse("[a] {b}");
        assertEquals(ParameterSentence.parse("[Not: a] {b}"), sentence.withPrefix(ParameterSentence.parse("[Not: ]")));
        assertEquals(ParameterSentence.parse("Not [a] {b}"), sentence.withPrefix(ParameterSentence.parse("Not ")));
        assertEquals(sentence, sentence.withPrefix(ParameterSentence.parse("")));
        assertEquals(sentence, ParameterSentence.parse("").withPrefix(sentence));
        // The original never changes
        assertEquals(ParameterSentence.parse("[a] {b}"), sentence);
        assertEquals(ParameterSentence.parse("[a] {b}").hashCode(), sentence.hashCode());
    }

    @Test
    void findsTypos() {
        ParameterSentence sentence = ParameterSentence.parse("{speed} {typo} {old_speed} {Mode} {typo} {speed}");
        assertEquals(List.of("speed", "typo", "old_speed", "Mode", "typo", "speed"), sentence.getParameterNames());
        assertEquals(List.of("typo", "Mode"), sentence.findUnknownNames(PARAMETERS));
    }

    @Test
    void formatsValuesLikeUsersSeeThem() {
        ParameterSentence sentence = ParameterSentence.parse("{mode} is [not] \\{{old_speed}\\} {typo}");
        assertEquals("Fast is not {80} {typo}", sentence.format(PARAMETERS, new ParameterValues(Map.of("mode", "FAST", "speed", "0.8"))));
        // Missing values show the default one, and unreadable ones stay the way they are
        assertEquals("Slow is not {50} {typo}", sentence.format(PARAMETERS, new ParameterValues()));
        assertEquals("$$x is not {y} {typo}", sentence.format(PARAMETERS, new ParameterValues(Map.of("mode", "$$x", "speed", "y"))));
        // The type can depend on other values
        ParameterSentence secret = ParameterSentence.parse("{secret}");
        assertEquals("05", secret.format(PARAMETERS, new ParameterValues(Map.of("secret", "05"))));
        assertEquals("5", secret.format(PARAMETERS, new ParameterValues(Map.of("secret", "05", "mode", "fast"))));
    }

    @Test
    void emptyValuesShowTheirOwnText() {
        ParameterSentence sentence = ParameterSentence.parse("{speed}|{secret}");
        Language originalLanguage = Language.getInstance();
        try {
            TestTranslations.useTranslations(Map.of("test.speed.empty", "<any>"));
            for (String value : List.of("", " ")) assertEquals("<any>|" + value, sentence.format(PARAMETERS, new ParameterValues(Map.of("speed", value, "secret", value))));
            assertEquals("50|", sentence.format(PARAMETERS, new ParameterValues()));
        } finally {
            Language.inject(originalLanguage);
        }
    }

    private static void assertParts(@NotNull String sentence, @NotNull Part... parts) {
        assertEquals(List.of(parts), ParameterSentence.parse(sentence).getParts());
    }

    @NotNull
    private static Text text(@NotNull String text) {
        return new Text(text, false);
    }

    @NotNull
    private static Text highlighted(@NotNull String text) {
        return new Text(text, true);
    }

    @NotNull
    private static Slot slot(@NotNull String parameterName) {
        return new Slot(parameterName);
    }

}
