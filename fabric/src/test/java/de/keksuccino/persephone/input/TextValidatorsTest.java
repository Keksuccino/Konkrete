package de.keksuccino.persephone.input;

import de.keksuccino.persephone.text.CharacterFilter;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextValidatorsTest {

    @Test
    void nobodyAcceptsNull() {
        List<Predicate<String>> validators = List.of(TextValidators.NOT_EMPTY, TextValidators.NOT_BLANK, TextValidators.INTEGER, TextValidators.DECIMAL, TextValidators.COLOR, TextValidators.WEB_URL,
                TextValidators.intInRange(0, 1), TextValidators.characters(CharacterFilter.DIGITS), TextValidators.optional(TextValidators.INTEGER));
        for (Predicate<String> validator : validators) {
            assertFalse(validator.test(null));
        }
    }

    @Test
    void numbersHaveToBeRealNumbers() {
        assertTrue(TextValidators.INTEGER.test("-5"));
        assertFalse(TextValidators.INTEGER.test("5-5"));
        assertFalse(TextValidators.INTEGER.test(""));
        assertTrue(TextValidators.DECIMAL.test("2.5"));
        assertFalse(TextValidators.DECIMAL.test("1.2.3"));
    }

    @Test
    void rangeIncludesBothEnds() {
        Predicate<String> port = TextValidators.intInRange(1, 65535);
        assertTrue(port.test("1"));
        assertTrue(port.test("65535"));
        assertFalse(port.test("0"));
        assertFalse(port.test("65536"));
        assertFalse(port.test("99999999999"));
    }

    @Test
    void optionalOnlyAddsEmptyText() {
        Predicate<String> optional = TextValidators.optional(TextValidators.INTEGER);
        assertTrue(optional.test(""));
        assertTrue(optional.test("5"));
        assertFalse(optional.test(" "));
    }

}
