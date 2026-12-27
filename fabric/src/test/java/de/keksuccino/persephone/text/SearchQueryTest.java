package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class SearchQueryTest {

    @Test
    void everyWordHasToMatchSomewhere() {
        SearchQuery query = SearchQuery.of("  stone \t BRICK ");
        assertTrue(query.matches("Mossy Bricks (Stone)"));
        assertTrue(query.matches("Brick", null, "Made of stone"));
        assertFalse(query.matches("Stone", "Block"));
        assertFalse(query.matches());
        assertFalse(query.matches((String) null));
    }

    @Test
    void emptyQueriesMatchEverything() {
        for (String text : new String[]{null, "", " \n"}) {
            SearchQuery query = SearchQuery.of(text);
            assertTrue(query.isEmpty());
            assertTrue(query.matches("anything"));
            assertEquals(List.of("b", "a"), query.rank(List.of("b", "a"), Function.identity()));
        }
    }

    @Test
    void ignoresAccentsInBothTexts() {
        assertTrue(SearchQuery.of("creme").matches("Crème"));
        assertTrue(SearchQuery.of("crème").matches("CREME"));
        assertTrue(SearchQuery.of("ÜBER").matches("über"));
        assertTrue(SearchQuery.of("й").matches("Йогурт"));
        assertFalse(SearchQuery.of("й").matches("и"));
        assertTrue(SearchQuery.of("ΘΕΣ").matches("Θέση"));
        assertTrue(SearchQuery.of("한").matches("\u1112\u1161\u11AB"));
    }

    @Test
    void ranksTheBestMatchesFirst() {
        List<String> names = List.of("Redstone Block", "Stone Brick Wall", "Sandstone", "Stonecutter", "Stone", "Dirt", "Sotne");
        assertEquals(List.of("Stone", "Stone Brick Wall", "Stonecutter", "Sandstone", "Redstone Block", "Sotne"), SearchQuery.of("stone").rank(names, Function.identity()));
    }

    @Test
    void findsWordsWithTypos() {
        List<String> names = List.of("Diamond Sword", "Diamond Pickaxe", "Golden Sword", "Cake");
        assertEquals(List.of("Diamond Sword", "Diamond Pickaxe"), SearchQuery.of("dimaond").rank(names, Function.identity()));
        assertEquals(List.of("Diamond Sword"), SearchQuery.of("daimond sw").rank(names, Function.identity()));
        assertEquals(List.of("Diamond Pickaxe"), SearchQuery.of("piikcaxe").rank(names, Function.identity()));
        // Words with 4 letters or more can have one typo, and longer ones can have two
        assertEquals(List.of("Cake"), SearchQuery.of("ckae").rank(names, Function.identity()));
        assertEquals(List.of(), SearchQuery.of("glodn").rank(names, Function.identity()));
        // Not completely typed yet
        assertEquals(List.of("Diamond Sword", "Diamond Pickaxe"), SearchQuery.of("dimao").rank(names, Function.identity()));
        // Too short to allow typos
        assertEquals(List.of(), SearchQuery.of("cat").rank(names, Function.identity()));
    }

    @Test
    void ranksWordsWithPunctuation() {
        assertEquals(List.of("T-Rex Skull", "at-rex"), SearchQuery.of("t-rex").rank(List.of("at-rex", "T-Rex Skull"), Function.identity()));
        assertEquals(List.of("Jack-o-Lantern"), SearchQuery.of("jack-o-lantrn").rank(List.of("Jack", "Jack-o-Lantern"), Function.identity()));
        assertEquals(List.of("C++", "C Compiler"), SearchQuery.of("c++").rank(List.of("C Compiler", "Java", "C++"), Function.identity()));
        assertEquals(List.of(), SearchQuery.of("++").rank(List.of("Java"), Function.identity()));
        assertEquals(List.of(), SearchQuery.of("a").rank(Collections.singletonList("x"), entry -> null));
    }

}
