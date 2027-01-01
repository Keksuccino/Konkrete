package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.registry.Availability;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Parameters keep the order they have in the text, no matter which way their placeholder gets replaced. Placeholders with side effects can depend on it.
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderParserParameterOrderTest {

    private static final String IDENTIFIER = "parameter_order_test";
    private static final String VALUE_IDENTIFIER = "parameter_order_test_value";
    /** The values in the order they got replaced. */
    private static final List<String> REPLACED_VALUES = new ArrayList<>();

    @BeforeAll
    static void registerPlaceholders() {
        SimplePlaceholder.Builder builder = SimplePlaceholder.builder(IDENTIFIER, Availability.EVERYWHERE, dps -> String.join("", dps.params.keySet()));
        for (String name : "abcdef".split("")) builder.parameter(name, "");
        PlaceholderRegistry.register("persephone_test", builder.build());
        PlaceholderRegistry.register("persephone_test", SimplePlaceholder.builder(VALUE_IDENTIFIER, Availability.EVERYWHERE, dps -> {
            REPLACED_VALUES.add(dps.getValue("name"));
            return "";
        }).parameter("name", "").build());
    }

    @BeforeEach
    void forgetReplacedValues() {
        REPLACED_VALUES.clear();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcdef", "fedcba", "dbface", "fa"})
    void parametersKeepTheOrderOfTheText(String names) {
        String text = placeholder(names);
        // The second time, the text is already compiled
        for (int i = 0; i < 2; i++) assertReplacedInOrder(names, PlaceholderParser.replacePlaceholders(text));
        assertReplacedInOrder(names, PlaceholderParser.preview(text).text());
        ParsedPlaceholder parsed = PlaceholderParser.findPlaceholders(text).getFirst();
        assertReplacedInOrder(names, parsed.getReplacement());
        assertEquals(text, DeserializedPlaceholderString.build(IDENTIFIER, parsed.getParameters()).toString());
    }

    private static void assertReplacedInOrder(@NotNull String names, @NotNull String replacement) {
        assertEquals(names, replacement);
        assertEquals(names, String.join("", REPLACED_VALUES));
        REPLACED_VALUES.clear();
    }

    /**
     * @param names The names of the parameters, which all have one letter.
     */
    @NotNull
    private static String placeholder(@NotNull String names) {
        List<String> namesAndValues = new ArrayList<>();
        for (String name : names.split("")) {
            namesAndValues.add(name);
            namesAndValues.add(DeserializedPlaceholderString.of(VALUE_IDENTIFIER, "name", name).toString());
        }
        return DeserializedPlaceholderString.of(IDENTIFIER, namesAndValues.toArray(String[]::new)).toString();
    }

}
