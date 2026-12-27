package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class TextSimilarityTest {

    @Test
    void countsTypos() {
        assertEquals(0, TextSimilarity.getDistance("reload", "reload"));
        assertEquals(1, TextSimilarity.getDistance("relaod", "reload"));
        assertEquals(1, TextSimilarity.getDistance("relod", "reload"));
        assertEquals(3, TextSimilarity.getDistance("kitten", "sitting"));
        assertEquals(3, TextSimilarity.getDistance("", "abc"));
        assertEquals(1, TextSimilarity.getDistance("dimao", "diamond", true));
    }

    @Test
    void givesTheSameResultsAsTheDefinitionOfTheAlgorithm() {
        SplittableRandom random = new SplittableRandom(5L);
        for (int i = 0; i < 3_000; i++) {
            String first = TextGenerator.randomText(random, random.nextInt(6), "abc");
            String second = TextGenerator.randomText(random, random.nextInt(6), "abc");
            assertEquals(getDistanceSlowly(first, second), TextSimilarity.getDistance(first, second), first + " " + second);
            int shortest = Integer.MAX_VALUE;
            for (int end = 0; end <= second.length(); end++) shortest = Math.min(shortest, getDistanceSlowly(first, second.substring(0, end)));
            assertEquals(shortest, TextSimilarity.getDistance(first, second, true), first + " " + second);
        }
    }

    private static int getDistanceSlowly(String first, String second) {
        if (first.isEmpty() || second.isEmpty()) return first.length() + second.length();
        String shorterFirst = first.substring(0, first.length() - 1);
        String shorterSecond = second.substring(0, second.length() - 1);
        char firstEnd = first.charAt(first.length() - 1);
        char secondEnd = second.charAt(second.length() - 1);
        int distance = getDistanceSlowly(shorterFirst, shorterSecond) + ((firstEnd == secondEnd) ? 0 : 1);
        distance = Math.min(distance, 1 + Math.min(getDistanceSlowly(shorterFirst, second), getDistanceSlowly(first, shorterSecond)));
        if (shorterFirst.isEmpty() || shorterSecond.isEmpty() || !shorterFirst.endsWith("" + secondEnd) || !shorterSecond.endsWith("" + firstEnd)) return distance;
        return Math.min(distance, 1 + getDistanceSlowly(shorterFirst.substring(0, shorterFirst.length() - 1), shorterSecond.substring(0, shorterSecond.length() - 1)));
    }

    @Test
    void measuresSimilarity() {
        assertEquals(1.0D, TextSimilarity.getSimilarity("Crème", "CREME"));
        assertEquals(1.0D, TextSimilarity.getSimilarity("", ""));
        assertEquals(0.0D, TextSimilarity.getSimilarity("abc", "xyz"));
        assertEquals(0.75D, TextSimilarity.getSimilarity("abcd", "abcx"));
    }

    @Test
    void suggestsTheClosestText() {
        List<String> commands = List.of("help", "Reload", "reset", "the");
        assertEquals("Reload", TextSimilarity.findClosest("relaod", commands));
        assertEquals("reset", TextSimilarity.findClosest("RESET", commands));
        assertEquals("the", TextSimilarity.findClosest("teh", commands));
        assertEquals("abcdef", TextSimilarity.findClosest("abcdeg", List.of("abcdxx", "abcdef", "abcdxg")));
        assertEquals("Reload", TextSimilarity.findClosest("Reload", List.of("reload", "Reload")));
        assertNull(TextSimilarity.findClosest("quit", commands));
        assertNull(TextSimilarity.findClosest("x", List.of("y")));
        assertNull(TextSimilarity.findClosest("help", List.of()));
    }

}
