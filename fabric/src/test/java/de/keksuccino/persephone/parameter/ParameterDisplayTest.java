package de.keksuccino.persephone.parameter;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Uses its own translations, so real ones can change without breaking this.
 */
class ParameterDisplayTest {

    private final Language originalLanguage = Language.getInstance();

    @BeforeEach
    void removeTranslations() {
        useTranslations(Map.of());
    }

    @AfterEach
    void restoreLanguage() {
        Language.inject(this.originalLanguage);
    }

    @ParameterizedTest
    @CsvSource({"100, 0.8, 80", "100, 0.07, 7", "0.001, 2500, 2.5", "-1, 5, -5", "1, 5, 5"})
    void convertsDisplayedNumbersInBothDirections(double scale, double number, double displayedNumber) {
        Parameter parameter = Parameter.builder("a", ParameterType.DECIMAL).displayScale(scale).build();
        assertEquals(displayedNumber, parameter.toDisplayedNumber(number), 1.0E-9D);
        assertEquals(number, parameter.fromDisplayedNumber(displayedNumber), 1.0E-9D);
    }

    @ParameterizedTest
    @CsvSource({"DECIMAL, 100, 0.8, 80", "DECIMAL, 100, 0.07, 7", "DECIMAL, 1, 0.123456, 0.1235", "DECIMAL, 1, 1.50, 1.5", "DECIMAL, 1, 1e9, 1000000000", "DECIMAL, 1, -0, 0", "INTEGER, 1, 5, 5", "INTEGER, 1, ' 1 0\n', 10", "INTEGER, 0.05, 30, 1.5"})
    void showsNumbers(ParameterType type, double scale, String value, String expected) {
        assertEquals(expected, Parameter.builder("a", type).displayScale(scale).build().getDisplayText(value));
    }

    @ParameterizedTest
    @EnumSource
    void showsUnits(NumberUnit unit) {
        useTranslations(Map.of(unit.getLocalizationKey(), "<%s " + unit + ">"));
        Parameter parameter = Parameter.builder("a", ParameterType.DECIMAL).displayScale(100.0D).unit(unit).build();
        assertEquals("<80 " + unit + ">", parameter.getDisplayText("0.80"));
        assertEquals("$$scale", parameter.getDisplayText("$$scale"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "unknown", "{\"placeholder\":\"x\"}", "NaN"})
    void showsUnreadableValuesTheWayTheyAre(String value) {
        for (ParameterType type : ParameterType.values()) {
            Parameter parameter = Parameter.builder("a", type).options("first").lookup(ParameterLookups.ITEMS).unit(NumberUnit.PERCENT).build();
            assertEquals(value, parameter.getDisplayText(value), type.toString());
        }
    }

    @Test
    void showsBooleansLikeMinecraft() {
        useTranslations(Map.of("options.on", "<on>", "options.off", "<off>"));
        Parameter parameter = Parameter.builder("a", ParameterType.BOOLEAN).build();
        assertEquals(CommonComponents.OPTION_ON.getString(), parameter.getDisplayText(" TRUE"));
        assertEquals(CommonComponents.OPTION_OFF.getString(), parameter.getDisplayText("false"));
    }

    @Test
    void missingTranslationsBecomeReadableNames() {
        for (Parameter parameter : List.of(createChoice().build(), createChoice().localizationKey("test").build())) {
            assertEquals("Mouse Pos X", parameter.getDisplayName());
            assertEquals("Upper Left", parameter.getDisplayText(" UPPER_LEFT"));
            assertEquals("Upper Left", parameter.getDisplayText("top"));
            assertNull(parameter.getDescription());
            assertNull(parameter.getEmptyText());
        }
    }

    @Test
    void findsAllTranslations() {
        useTranslations(Map.of("test.name", "<name>", "test.desc", "<description>", "test.empty", "<empty>", "test.options.upper_left", "<option>"));
        Parameter parameter = createChoice().localizationKey("test").build();
        assertEquals("<name>", parameter.getDisplayName());
        assertEquals("<description>", parameter.getDescription());
        assertEquals("<empty>", parameter.getEmptyText());
        assertEquals("<option>", parameter.getDisplayName(parameter.getOptions().getFirst()));
        // Aliases have the name of their option
        assertEquals("<option>", parameter.getDisplayText("Top"));
    }

    @NotNull
    private static Parameter.Builder createChoice() {
        return Parameter.builder("mouse_pos_x", ParameterType.CHOICE).option("upper_left", "top");
    }

    private static void useTranslations(@NotNull Map<String, String> translations) {
        Language.inject(new Language() {

            @Override
            public String getOrDefault(String key, String fallback) {
                return translations.getOrDefault(key, fallback);
            }

            @Override
            public boolean has(String key) {
                return translations.containsKey(key);
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                throw new UnsupportedOperationException();
            }

        });
    }

}
