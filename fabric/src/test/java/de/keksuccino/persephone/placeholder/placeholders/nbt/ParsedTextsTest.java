package de.keksuccino.persephone.placeholder.placeholders.nbt;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ParsedTextsTest {

    @Test
    void textsOnlyGetParsedOnce() {
        List<String> parsed = new ArrayList<>();
        ParsedTexts<Integer> texts = new ParsedTexts<>(2, text -> {
            parsed.add(text);
            return text.equals("invalid") ? null : text.length();
        });

        assertEquals(3, texts.get("one"));
        assertNull(texts.get("invalid"));
        assertEquals(3, texts.get("one"));
        assertNull(texts.get("invalid"));
        assertEquals(List.of("one", "invalid"), parsed);

        // Only has space for two, so this removes the one that nobody needed for the longest time
        texts.get("three");
        texts.get("invalid");
        texts.get("one");
        assertEquals(List.of("one", "invalid", "three", "one"), parsed);
    }

}
