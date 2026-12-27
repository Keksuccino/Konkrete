package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TextTemplateTest {

    @Test
    void fillsInValues() {
        assertEquals("Hello Tim, you have 5 messages, Tim", TextTemplate.fill("Hello {player}, you have {count} messages, {player}", Map.of("player", "Tim", "count", 5)));
        assertEquals("<b>", TextTemplate.fill("{b}", name -> "<" + name + ">"));
        String text = new String("nothing { to } {} do {");
        assertSame(text, TextTemplate.fill(text, Map.of("a", "b")));
    }

    @Test
    void neverLooksAtInsertedValues() {
        assertEquals("{b}{a}", TextTemplate.fill("{a}{b}", Map.of("a", "{b}", "b", "{a}")));
        assertEquals("{b}", TextTemplate.fill("{{a}}", Map.of("a", "b", "b", "c")));
    }

    @Test
    void unknownNamesAndSingleMarkersDontHideOtherNames() {
        assertEquals("{x} { 1 } 1 {", TextTemplate.fill("{x} { {a} } {a} {", Map.of("a", 1)));
        assertEquals("100% of 1, 5%", TextTemplate.fill("100% of %a%, 5%", "%", "%", Map.of("a", 1)));
        assertEquals("${b} 1 {a}", TextTemplate.fill("${b} ${a} {a}", "${", "}", Map.of("a", 1)));
        assertThrows(IllegalArgumentException.class, () -> TextTemplate.fill("a", "", "}", Map.of()));
    }

    @Test
    void onlyAsksForNamesInTheText() {
        List<String> names = new ArrayList<>();
        assertEquals("{a} {b}", TextTemplate.fill("{a} {b}", name -> {
            names.add(name);
            return null;
        }));
        assertEquals(List.of("a", "b"), names);
    }

}
