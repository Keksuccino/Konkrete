package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code $$name} references to the variables of mods get resolved after placeholders got replaced,
 * so the parser has to treat texts with such a reference like texts with placeholders.
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderParserVariablesTest {

    private final List<VariableSource> sources = new ArrayList<>();

    @AfterEach
    void removeSources() {
        this.sources.forEach(VariableReferences::removeSource);
    }

    @Test
    void variablesGetResolvedByEveryParsingVariant() {
        this.addVariables(Map.of("coins", "25", "c", "short"));
        assertEquals("Coins: 25", PlaceholderParser.replacePlaceholders("Coins: $$coins"));
        assertEquals("short", PlaceholderParser.replacePlaceholders("$$c"));
        assertEquals("Coins: 25 echo $$unknown", PlaceholderParser.replacePlaceholders("Coins: $$coins " + TestPlaceholders.echo("echo") + " $$unknown"));
        assertEquals("&aCoins: 25", PlaceholderParser.replacePlaceholdersPreservingFormattingCodes("&aCoins: $$coins"));
        assertEquals("§aCoins: 25", PlaceholderParser.replacePlaceholdersWithoutLengthLimit("&aCoins: $$coins", false));
    }

    @Test
    void variablesInValuesGetResolvedBeforeThePlaceholderUsesThem() {
        this.addVariables(Map.of("key", "variables_test_key"));
        TestPlaceholders.setValue("variables_test_key", "found");
        assertEquals("found", PlaceholderParser.replacePlaceholders(TestPlaceholders.value("$$key")));
    }

    @Test
    void formattingCodesInVariablesStayAsTheyAre() {
        this.addVariables(Map.of("name", "&aSteve"));
        assertEquals("§b&aSteve", PlaceholderParser.replacePlaceholders("&b$$name"));
    }

    @Test
    void longestNameOfAllModsWinsAndTheFirstModKeepsSharedNames() {
        this.addVariables(Map.of("coins", "first", "a", "$$coins"));
        this.addVariables(Map.of("coins", "second", "coins_record", "record"));
        assertEquals("first record $$coins", PlaceholderParser.replacePlaceholders("$$coins $$coins_record $$a"));
        assertEquals(new VariableReferences.Reference(12, "record"), VariableReferences.find("$$coins_record", 2));
    }

    @Test
    void onlySourceResolvesTheWholeTextAtOnce() {
        AtomicInteger resolvedTexts = new AtomicInteger();
        VariableSource source = new VariableSource() {

            @Override
            public VariableReferences.Reference find(@NotNull String text, int nameStart) {
                return new VariableReferences.Reference(1, "single");
            }

            @Override
            public @NotNull String resolve(@NotNull String text) {
                resolvedTexts.incrementAndGet();
                return "whole";
            }

        };
        this.addSource(source);
        assertEquals("whole", PlaceholderParser.replacePlaceholders("$$a $$b"));
        assertEquals(1, resolvedTexts.get());
        this.addVariables(Map.of());
        assertEquals("single single", PlaceholderParser.replacePlaceholders("$$a $$b"));
        assertEquals(1, resolvedTexts.get());
    }

    @Test
    void addingAndRemovingVariablesMakesCachedResultsUnusable() {
        TestPlaceholderCaching.on();
        assertEquals("$$cached", PlaceholderParser.replacePlaceholders("$$cached"));
        VariableSource source = this.addVariables(Map.of("cached", "value"));
        assertEquals("value", PlaceholderParser.replacePlaceholders("$$cached"));
        VariableReferences.removeSource(source);
        assertEquals("$$cached", PlaceholderParser.replacePlaceholders("$$cached"));
    }

    @Test
    void revisionChangesWithEverySource() {
        AtomicLong revision = new AtomicLong();
        long before = VariableReferences.getRevision();
        for (int i = 0; i < 2; i++) {
            this.addSource(new VariableSource() {

                @Override
                public VariableReferences.Reference find(@NotNull String text, int nameStart) {
                    return null;
                }

                @Override
                public long getRevision() {
                    return revision.get();
                }

            });
        }
        long added = VariableReferences.getRevision();
        assertNotEquals(before, added);
        assertEquals(added, VariableReferences.getRevision());
        revision.incrementAndGet();
        assertNotEquals(added, VariableReferences.getRevision());
    }

    @ParameterizedTest
    @ValueSource(strings = {"$$a", "$$$", "Coins: $$coins", "$$coins and more text", "{\"placeholder\":\"player_name\"}"})
    void textWithPlaceholdersOrReferencesContainsPlaceholders(String text) {
        assertTrue(PlaceholderParser.containsPlaceholders(text));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"$", "$$", "a$$", "Costs 5$ or $6", "Ends with $$", "&aPlain text without anything"})
    void textWithoutPlaceholdersOrReferencesStaysAsItIs(String text) {
        assertFalse(PlaceholderParser.containsPlaceholders(text));
        assertEquals((text != null) ? text : "", PlaceholderParser.replacePlaceholders(text));
    }

    @NotNull
    private VariableSource addVariables(@NotNull Map<String, String> variables) {
        return this.addSource((text, nameStart) -> {
            String name = VariableReferences.findLongestName(text, nameStart, variables.keySet(), Function.identity());
            return (name != null) ? new VariableReferences.Reference(name.length(), variables.get(name)) : null;
        });
    }

    @NotNull
    private VariableSource addSource(@NotNull VariableSource source) {
        this.sources.add(source);
        VariableReferences.addSource(source);
        return source;
    }

}
