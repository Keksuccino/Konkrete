package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyValueListFormatTest {

    private static final KeyValueListFormat SIMPLE = new KeyValueListFormat(",", ":");

    @NotNull
    private static List<KeyValueListFormat> getFormats() {
        return List.of(SIMPLE, new KeyValueListFormat("%:%", "=>"), new KeyValueListFormat("=>", "%:%"), new KeyValueListFormat("\n", "="));
    }

    @Test
    void readsEntries() {
        assertEquals(List.of(Map.entry("1", "first"), Map.entry("2", "second")), SIMPLE.parse("1:first,2:second"));
        assertEquals(List.of(Map.entry("a b", "c d"), Map.entry("e", "f")), SIMPLE.parse(" a b\t: c d \n,\ne:f "));
        assertEquals(List.of(Map.entry("url", "https://a:80")), SIMPLE.parse("url:https://a:80"));
        assertEquals(List.of(Map.entry("a", ""), Map.entry("", "b"), Map.entry("", "")), SIMPLE.parse("a:,:b,:"));
        assertEquals(List.of(Map.entry("a", "1"), Map.entry("a", "2")), SIMPLE.parse("a:1,a:2"));
        assertEquals(List.of(Map.entry("b", "1")), SIMPLE.parse(",,a, ,b:1,"));
        assertEquals(List.of(), SIMPLE.parse(""));
        assertEquals(List.of(), SIMPLE.parse("a,b,c"));
    }

    @ParameterizedTest
    @CsvSource({"%:%, =>", "=>, %:%"})
    void readsEntriesWithLongSeparators(String entrySeparator, String keySeparator) {
        KeyValueListFormat format = new KeyValueListFormat(entrySeparator, keySeparator);
        String list = " a " + keySeparator + " 5:5% = > " + entrySeparator + " no separator " + entrySeparator + " b" + keySeparator + keySeparator + "c";
        assertEquals(List.of(Map.entry("a", "5:5% = >"), Map.entry("b", keySeparator + "c")), format.parse(list));
        assertEquals("5:5% = >", format.find(list, "a"));
        assertEquals(keySeparator + "c", format.find(list, "b"));
    }

    @Test
    void separatorsBelongToOnlyOneEntry() {
        // The first ":" of "::" looks like a key separator, but already belongs to the next entry separator
        assertEquals(List.of(Map.entry("b", "1")), new KeyValueListFormat("::", ":").parse("a::b:1"));
    }

    @Test
    void findsTheFirstEntry() {
        assertEquals("1", SIMPLE.find("b, a :1,a:2", "a"));
        assertEquals("", SIMPLE.find("a:,b:2", "a"));
        assertEquals("2", SIMPLE.find(":2", ""));
        for (String key : List.of("A", " a", "b", "", "1")) assertNull(SIMPLE.find("a:1,b", key), key);
        assertNull(SIMPLE.find("", ""));
    }

    @ParameterizedTest
    @MethodSource("getFormats")
    void findAndParseAlwaysAgree(KeyValueListFormat format) {
        Random random = new Random(26L);
        for (int i = 0; i < 5000; i++) {
            String list = createRandomList(random, format);
            List<Map.Entry<String, String>> entries = format.parse(list);
            Set<String> keys = new HashSet<>(List.of("a", "", "ab", "%"));
            for (Map.Entry<String, String> entry : entries) keys.add(entry.getKey());
            for (String key : keys) {
                String expected = entries.stream().filter(entry -> entry.getKey().equals(key)).map(Map.Entry::getValue).findFirst().orElse(null);
                assertEquals(expected, format.find(list, key), () -> "'" + key + "' in '" + list + "'");
            }
        }
    }

    @Test
    void findsTheSameAsTheReferenceLoop() {
        Random random = new Random(4L);
        for (int i = 0; i < 20000; i++) {
            String list = createRandomList(random, SIMPLE);
            for (String key : List.of("a", "b", "", "ab", " a", "a b", "=")) assertEquals(findWithReferenceLoop(list, key), SIMPLE.find(list, key), () -> "'" + key + "' in '" + list + "'");
        }
    }

    @ParameterizedTest
    @MethodSource("getFormats")
    void writtenListsStayTheSame(KeyValueListFormat format) {
        Random random = new Random(1L);
        String[] texts = {"", "a", "b c", "12", "ä\uD83D\uDE00", "a.b", "[x]"};
        for (int i = 0; i < 500; i++) {
            List<Map.Entry<String, String>> entries = new ArrayList<>();
            for (int size = random.nextInt(5); size > 0; size--) entries.add(Map.entry(texts[random.nextInt(texts.length)], texts[random.nextInt(texts.length)]));
            String list = format.write(entries);
            assertEquals(entries, format.parse(list), list);
        }
        assertEquals("a" + format.keySeparator() + "1" + format.entrySeparator() + "b" + format.keySeparator() + "2", format.write(List.of(Map.entry("a", "1"), Map.entry("b", "2"))));
    }

    @Test
    void valuesCanHaveTheKeySeparator() {
        List<Map.Entry<String, String>> entries = List.of(Map.entry("url", "https://a:80"), Map.entry("", ":"));
        assertEquals(entries, SIMPLE.parse(SIMPLE.write(entries)));
    }

    @ParameterizedTest
    @MethodSource("getFormats")
    void entriesNeverChangeWhileWritingThem(KeyValueListFormat format) {
        assertTrue(format.canWrite("key", "value" + format.keySeparator() + "value"));
        assertTrue(format.canWrite(" key ", ""));
        assertFalse(format.canWrite("key" + format.keySeparator(), "value"));
        assertFalse(format.canWrite("key" + format.entrySeparator(), "value"));
        assertFalse(format.canWrite("key", "value" + format.entrySeparator() + "value"));
        assertThrows(IllegalArgumentException.class, () -> format.write(List.of(Map.entry("a", "1"), Map.entry("b", "x" + format.entrySeparator() + "x"))));
    }

    @Test
    void separatorsCantStartInAValue() {
        assertFalse(new KeyValueListFormat("%:%", "=>").canWrite("a", "b%:"));
        assertTrue(new KeyValueListFormat("%:%", "=>").canWrite("a", "50%"));
    }

    @Test
    void rejectsSeparatorsThatCantWork() {
        assertThrows(IllegalArgumentException.class, () -> new KeyValueListFormat("", ":"));
        assertThrows(IllegalArgumentException.class, () -> new KeyValueListFormat(",", ""));
        assertThrows(IllegalArgumentException.class, () -> new KeyValueListFormat(":", "::"));
    }

    /**
     * Searching the rest of the list for every entry would take minutes for this one.
     */
    @Test
    void longListsWithoutKeySeparatorsAreFast() {
        String list = "ab,".repeat(2_000_000) + "c:1";
        assertTimeoutPreemptively(Duration.ofSeconds(20L), () -> assertEquals("1", SIMPLE.find(list, "c")));
    }

    @NotNull
    private static String createRandomList(@NotNull Random random, @NotNull KeyValueListFormat format) {
        String[] parts = {format.entrySeparator(), format.keySeparator(), format.entrySeparator(), format.keySeparator(), "a", "b", " ", "\t", "\n", "%", ":", "=", ">", ","};
        StringBuilder list = new StringBuilder();
        for (int length = random.nextInt(16); length > 0; length--) list.append(parts[random.nextInt(parts.length)]);
        return list.toString();
    }

    /**
     * The straightforward way to find something in lists like {@code 1:first,2:second}. Texts of users depend on exactly these results.
     */
    @Nullable
    private static String findWithReferenceLoop(@NotNull String list, @NotNull String key) {
        int start = 0;
        while (start < list.length()) {
            int end = list.indexOf(',', start);
            if (end < 0) end = list.length();
            int colon = list.indexOf(':', start, end);
            if ((colon >= 0) && list.substring(start, colon).trim().equals(key)) return list.substring(colon + 1, end).trim();
            start = end + 1;
        }
        return null;
    }

}
