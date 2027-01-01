package de.keksuccino.persephone.condition.conditions.screen;

import de.keksuccino.persephone.testing.TestTranslations;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnabledResourcePacksTest {

    private final Language originalLanguage = Language.getInstance();
    private final EnabledResourcePacks enabledPacks = new EnabledResourcePacks();
    private final List<Pack> packs = List.of(createPack("programmer_art", Component.translatable("test.programmer_art")), createPack("file/§6Gold Pack.zip", Component.literal("§6Gold Pack.zip")));

    @BeforeEach
    void useTranslations() {
        TestTranslations.useTranslations(Map.of("test.programmer_art", "Programmer Art"));
    }

    @AfterEach
    void resetTranslations() {
        Language.inject(this.originalLanguage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"programmer_art", " Programmer art ", "file/§6Gold Pack.zip", "file/&6gold pack.zip", "&6Gold Pack.zip"})
    void findsPacksByIdAndTitle(String pack) {
        assertTrue(this.enabledPacks.contains(this.packs, pack));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "high_contrast", "Gold Pack.zip", "file/"})
    void otherPacksAreNotEnabled(String pack) {
        assertFalse(this.enabledPacks.contains(this.packs, pack));
    }

    @Test
    void noticesOtherPacks() {
        assertTrue(this.enabledPacks.contains(this.packs, "programmer_art"));
        assertFalse(this.enabledPacks.contains(List.of(createPack("high_contrast", Component.empty())), "programmer_art"));
        assertFalse(this.enabledPacks.contains(List.of(), "high_contrast"));
    }

    @Test
    void noticesOtherLanguages() {
        assertTrue(this.enabledPacks.contains(this.packs, "Programmer Art"));
        TestTranslations.useTranslations(Map.of("test.programmer_art", "Programmierer-Grafiken"));
        assertFalse(this.enabledPacks.contains(this.packs, "Programmer Art"));
        assertTrue(this.enabledPacks.contains(this.packs, "Programmierer-Grafiken"));
    }

    private static Pack createPack(String id, Component title) {
        return new Pack(new PackLocationInfo(id, title, PackSource.DEFAULT, Optional.empty()), null, null, null);
    }

}
