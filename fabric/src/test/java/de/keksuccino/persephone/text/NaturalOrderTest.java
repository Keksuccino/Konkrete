package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class NaturalOrderTest {

    @Test
    void sortsNumbersByTheirValue() {
        List<String> expected = List.of("", "2", "10", "File 5", "file", "file 1.txt", "file 02.txt", "file 2.txt", "file 10.txt", "file 10a", "file a", "v1.9", "v1.10", "v99999999999999999998", "v99999999999999999999", "v100000000000000000000");
        List<String> names = new ArrayList<>(expected.reversed());
        names.sort(NaturalOrder.CASE_SENSITIVE);
        assertEquals(expected, names);
    }

    @Test
    void ignoresCaseIfWanted() {
        List<String> names = new ArrayList<>(List.of("b", "a10", "A2", "B", "a2"));
        names.sort(NaturalOrder.IGNORE_CASE);
        assertEquals(List.of("A2", "a2", "a10", "B", "b"), names);
        names.sort(NaturalOrder.CASE_SENSITIVE);
        assertEquals(List.of("A2", "B", "a2", "a10", "b"), names);
    }

    @ParameterizedTest
    @EnumSource
    void neverContradictsItself(NaturalOrder order) {
        SplittableRandom random = new SplittableRandom(11L);
        for (int i = 0; i < 20_000; i++) {
            String a = TextGenerator.randomText(random, random.nextInt(5), "aAb01 2:/");
            String b = TextGenerator.randomText(random, random.nextInt(5), "aAb01 2:/");
            String c = TextGenerator.randomText(random, random.nextInt(5), "aAb01 2:/");
            assertEquals(Integer.signum(order.compare(a, b)), -Integer.signum(order.compare(b, a)));
            assertEquals(a.equals(b), order.compare(a, b) == 0);
            if ((order.compare(a, b) < 0) && (order.compare(b, c) < 0)) assertTrue(order.compare(a, c) < 0, a + " < " + b + " < " + c);
        }
    }

}
