package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.testing.TestTranslations;
import net.minecraft.locale.Language;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DescribableBuilderTest {

    private final Language originalLanguage = Language.getInstance();

    @AfterEach
    void restoreLanguage() {
        Language.inject(this.originalLanguage);
    }

    @Test
    void textsComeFromTheLanguageFileUnlessThereIsAnOwnOne() {
        TestTranslations.useTranslations(Map.of("some.key.name", "Translated Name", "some.key.desc", "Translated description"));
        ConfigurableSettings translated = new PlainBuilder("some_id").localizationKey("some.key").create();
        assertEquals("Translated Name", translated.displayName().get());
        assertEquals("Translated description", translated.description().get());
        ConfigurableSettings own = new PlainBuilder("some_id").displayName(() -> "Own Name").description(() -> "Own description").localizationKey("some.key").create();
        assertEquals("Own Name", own.displayName().get());
        assertEquals("Own description", own.description().get());
    }

    @Test
    void everythingIsOptional() {
        ConfigurableSettings settings = new PlainBuilder("some_id").localizationKey("missing.key").create();
        assertFalse(settings.displayName().get().isBlank());
        assertNull(settings.description().get());
        assertSame(Category.OTHER, settings.category());
        assertNull(settings.successor());
        assertNull(new PlainBuilder("some_id").create().description().get());
    }

    @Test
    void everythingArrivesInTheSettings() {
        ConfigurableSettings settings = new PlainBuilder("some_id").legacyIdentifiers("a").legacyIdentifiers("b", "c").category(Category.CHAT).successor("better_id").create();
        assertEquals("some_id", settings.id());
        assertEquals(List.of(Availability.WORLD), settings.availability());
        assertEquals(List.of("a", "b", "c"), settings.legacyIdentifiers());
        assertSame(Category.CHAT, settings.category());
        assertEquals("better_id", settings.successor());
    }

    @Test
    void configurableThingsAlsoHaveParametersAndLimits() {
        ConfigurableSettings settings = new FullBuilder().parameter("first", "1").localizationKey("some.key").parameter("second", "2").mainThreadOnly().clientOnly().legacyIdentifiers("old").createSettings();
        assertEquals(List.of("first", "second"), settings.parameters().stream().map(Parameter::getName).toList());
        assertEquals("some.key.params.first", settings.parameters().getFirst().getLocalizationKey());
        assertTrue(settings.mainThreadOnly() && settings.clientOnly());
        assertEquals(List.of("old"), settings.legacyIdentifiers());
        ConfigurableSettings defaults = new FullBuilder().createSettings();
        assertFalse(defaults.mainThreadOnly() || defaults.clientOnly());
    }

    private static final class PlainBuilder extends DescribableBuilder<PlainBuilder> {

        private PlainBuilder(@NotNull String id) {
            super(id, List.of(Availability.WORLD));
        }

        @Override
        @NotNull
        protected PlainBuilder self() {
            return this;
        }

        @NotNull
        private ConfigurableSettings create() {
            return this.createSettings(List.of(), false, false);
        }

    }

    private static final class FullBuilder extends ConfigurableBuilder<FullBuilder> {

        private FullBuilder() {
            super("some_id", List.of(Availability.WORLD));
        }

        @Override
        @NotNull
        protected FullBuilder self() {
            return this;
        }

    }

}
