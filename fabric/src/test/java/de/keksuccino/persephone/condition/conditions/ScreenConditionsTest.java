package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.testing.TestTranslations;
import de.keksuccino.persephone.window.cursor.StandardCursor;
import net.minecraft.client.CameraType;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenConditionsTest {

    private final Language originalLanguage = Language.getInstance();

    @BeforeEach
    void useTranslations() {
        TestTranslations.useTranslations(Map.of("options.title", "Options", "menu.game", "Options"));
    }

    @AfterEach
    void resetTranslations() {
        Language.inject(this.originalLanguage);
    }

    // ---------------------------------------- Titles ----------------------------------------

    @Test
    void findsTitlesByKeyAndByText() {
        Component title = Component.translatable("options.title");
        assertTrue(ScreenConditions.isTitle(title, "options.title"));
        assertTrue(ScreenConditions.isTitle(title, " Options "));
        assertFalse(ScreenConditions.isTitle(title, "options"));
        // The same text, but another screen
        assertFalse(ScreenConditions.isTitle(title, "menu.game"));
    }

    @Test
    void findsTitlesWithoutTranslation() {
        assertTrue(ScreenConditions.isTitle(Component.literal("My Chest"), "My Chest"));
        assertFalse(ScreenConditions.isTitle(Component.literal("Options"), "options.title"));
        assertTrue(ScreenConditions.isTitle(Component.translatableWithFallback("mymod.title", "My Mod"), "mymod.title"));
        assertTrue(ScreenConditions.isTitle(Component.translatableWithFallback("mymod.title", "My Mod"), "My Mod"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"&6Shop", "§6Shop"})
    void formattingCodesCanHaveBothPrefixes(String expected) {
        assertTrue(ScreenConditions.isTitle(Component.literal("  §6Shop"), expected));
        assertFalse(ScreenConditions.isTitle(Component.literal("Shop"), expected));
    }

    @Test
    void emptyTitlesAreNeverMet() {
        assertFalse(ScreenConditions.isTitle(Component.empty(), ""));
        assertFalse(ScreenConditions.isTitle(Component.literal(" "), " "));
    }

    // ---------------------------------------- Choices ----------------------------------------

    @ParameterizedTest
    @EnumSource(StandardCursor.class)
    void everyCursorHasItsOwnOption(StandardCursor cursor) {
        ParameterValues values = new ParameterValues(Map.of("type", cursor.name().toLowerCase(Locale.ROOT)));
        for (StandardCursor active : StandardCursor.values()) assertTrue(ScreenConditions.isPicked(values, ScreenConditions.CURSOR_TYPE, active) == (active == cursor));
    }

    @ParameterizedTest
    @CsvSource({"normal, ARROW", "writing, TEXT", "resize_all, MOVE"})
    void oldNamesOfCursorsStillWork(String name, StandardCursor cursor) {
        assertTrue(ScreenConditions.isPicked(new ParameterValues(Map.of("type", name)), ScreenConditions.CURSOR_TYPE, cursor));
    }

    @Test
    void onlyMissingChoicesUseTheDefaultOne() {
        assertTrue(ScreenConditions.isPicked(new ParameterValues(), ScreenConditions.PERSPECTIVE, CameraType.FIRST_PERSON));
        assertTrue(ScreenConditions.isPicked(new ParameterValues(Map.of("perspective", "third_person_back")), ScreenConditions.PERSPECTIVE, CameraType.THIRD_PERSON_BACK));
        for (String invalid : new String[] {"", "second_person"}) assertFalse(ScreenConditions.isPicked(new ParameterValues(Map.of("perspective", invalid)), ScreenConditions.PERSPECTIVE, CameraType.FIRST_PERSON));
    }

}
