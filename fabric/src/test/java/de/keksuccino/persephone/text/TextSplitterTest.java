package de.keksuccino.persephone.text;

import de.keksuccino.persephone.text.TextSplitter.KeyValue;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class TextSplitterTest {

    @Test
    void separatorsAreNoRegularExpressions() {
        assertEquals(List.of("a", "b", "", ""), TextSplitter.split("a|b||", "|"));
        assertEquals(List.of("a", "b"), TextSplitter.split("a.*b", ".*"));
        assertEquals(List.of("abc"), TextSplitter.split("abc", ""));
        assertEquals(List.of(""), TextSplitter.split("", ","));
        assertEquals(List.of("a", "b", "c"), TextSplitter.splitTrimmed(" a, b,,\tc ,", ","));
        assertEquals(List.of(), TextSplitter.splitTrimmed(" , ", ","));
        assertEquals(List.of("a", "b||c||"), TextSplitter.split("a||b||c||", "||", 2));
        assertEquals(List.of("a", "b", ""), TextSplitter.split("a||b||", "||", 5));
        assertEquals(List.of("a||b"), TextSplitter.split("a||b", "||", 1));
        assertThrows(IllegalArgumentException.class, () -> TextSplitter.split("a", ",", 0));
        assertEquals(List.of("a", ""), TextSplitter.split("a , ", ",", true, false));
        assertEquals(List.of("a ", " "), TextSplitter.split("a ,, ", ",", false, true));
    }

    @Test
    void splitsKeysAndValues() {
        assertEquals(new KeyValue("url", "a=b"), TextSplitter.splitKeyValue("url=a=b", "="));
        assertEquals(new KeyValue("key", "a value"), TextSplitter.splitKeyValue(" key =  a value ", "=").strip());
        assertEquals(new KeyValue("", ""), TextSplitter.splitKeyValue("::", "::"));
        assertNull(TextSplitter.splitKeyValue("abc", "="));
    }

    @Test
    void quotesProtectSeparators() {
        assertEquals(List.of("a", "b,c", "", "d\"e", ""), TextSplitter.splitQuoted("a,\"b,c\",,d\"\\\"\"e,", ','));
        assertEquals(List.of("C:\\new\\", "C:\\new\\"), TextSplitter.splitQuoted("C:\\new\\,\"C:\\new\\\\\"", ','));
        assertEquals(List.of("\\\\server\\share", "b"), TextSplitter.splitQuoted("\\\\server\\share,b", ','));
        assertEquals(List.of("a", "b,c"), TextSplitter.splitQuoted("a,\"b,c", ','));
        assertThrows(IllegalArgumentException.class, () -> TextSplitter.splitQuoted("a", '"'));
        assertEquals(List.of(""), TextSplitter.splitQuoted("", ','));
    }

    @Test
    void splitsArgumentsLikeACommandLine() {
        assertEquals(List.of("copy", "my file.txt", "to here", ""), TextSplitter.splitArguments("  copy \"my file.txt\"\t \nto\" \"here \"\"  "));
        assertEquals(List.of(), TextSplitter.splitArguments("  "));
    }

    @Test
    void backslashesProtectSeparators() {
        assertEquals(List.of("a,b", "c"), TextSplitter.splitEscaped("a\\,b,c", ','));
        assertEquals(List.of("a\\", "b\\c\\"), TextSplitter.splitEscaped("a\\\\,b\\c\\", ','));
        assertEquals("a\\,b,c\\\\", TextSplitter.joinEscaped(List.of("a,b", "c\\"), ','));
        assertThrows(IllegalArgumentException.class, () -> TextSplitter.splitEscaped("a", '\\'));
        assertThrows(IllegalArgumentException.class, () -> TextSplitter.joinEscaped(List.of("a"), '\\'));
    }

    @Test
    void joinedPartsAlwaysSplitIntoTheSamePartsAgain() {
        SplittableRandom random = new SplittableRandom(7L);
        for (int i = 0; i < 2_000; i++) {
            List<String> parts = new ArrayList<>();
            for (int part = random.nextInt(1, 5); part > 0; part--) parts.add(TextGenerator.randomText(random, random.nextInt(6), "a,\\\" n"));
            assertEquals(parts, TextSplitter.splitEscaped(TextSplitter.joinEscaped(parts, ','), ','));
            assertEquals(parts, TextSplitter.splitQuoted(String.join(",", parts.stream().map(TextEscaper::quote).toList()), ','));
            assertEquals(parts, TextSplitter.splitArguments(String.join(" ", parts.stream().map(TextEscaper::quote).toList())));
        }
    }

}
