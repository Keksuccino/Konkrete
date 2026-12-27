package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class TextGeneratorTest {

    @ParameterizedTest
    @CsvSource({"Name,Name 2", "Layout 2,Layout 5", "Layout 9,Layout 10", "Backup 2024,Backup 2024 2", "Name2,Name2 2", "' 7',' 7 2'", "7,7 2"})
    void addsOrIncreasesNumbers(String name, String expected) {
        Set<String> takenNames = Set.of("Name", "Layout 2", "Layout 3", "Layout 4", "Layout 9", "Backup 2024", "Name2", " 7", "7");
        assertEquals(expected, TextGenerator.createUniqueName(name, takenNames::contains));
        assertEquals("Free 1", TextGenerator.createUniqueName("Free 1", takenNames::contains));
    }

    @Test
    void supportsOtherSeparators() {
        List<String> takenNames = List.of("var_Copy", "var_Copy2", "id_2");
        assertEquals("var_Copy3", TextGenerator.createUniqueName("var_Copy", "", takenNames::contains));
        assertEquals("var_Copy3", TextGenerator.createUniqueName("var_Copy2", "", takenNames::contains));
        assertEquals("id_3", TextGenerator.createUniqueName("id_2", "_", takenNames::contains));
        assertEquals("shot_010", TextGenerator.createUniqueName("shot_009", "_", "shot_009"::equals));
    }

    @Test
    void createsRandomText() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 100; i++) ids.add(TextGenerator.randomId(12));
        assertEquals(100, ids.size());
        assertTrue(ids.stream().allMatch(id -> id.matches("[a-z0-9]{12}")));
        assertEquals("", TextGenerator.randomId(0));
        assertEquals("aaa", TextGenerator.randomText(3, "a"));
        assertEquals("😀😀", TextGenerator.randomText(2, "😀"));
        assertThrows(IllegalArgumentException.class, () -> TextGenerator.randomText(1, ""));
        assertThrows(IllegalArgumentException.class, () -> TextGenerator.randomId(-1));
        assertEquals(TextGenerator.randomText(new SplittableRandom(1L), 20, "abc"), TextGenerator.randomText(new SplittableRandom(1L), 20, "abc"));
    }

}
