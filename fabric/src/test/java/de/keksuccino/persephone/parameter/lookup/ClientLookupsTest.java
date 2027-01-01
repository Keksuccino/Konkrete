package de.keksuccino.persephone.parameter.lookup;

import de.keksuccino.persephone.level.LevelNames;
import de.keksuccino.persephone.parameter.ParameterLookup;
import de.keksuccino.persephone.parameter.ParameterLookups;
import net.minecraft.client.resources.language.LanguageInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ClientLookupsTest {

    @Test
    void everyLookupIsRegistered() throws IllegalAccessException {
        for (Field field : ParameterLookups.class.getFields()) {
            if (field.getType() == Identifier.class) assertNotNull(TestLookups.find((Identifier)field.get(null)), field.getName());
        }
    }

    @Test
    void currentLanguageComesFirst() {
        TreeMap<String, LanguageInfo> languages = new TreeMap<>(Map.of("de_de", language("Deutsch"), "en_us", language("English"), "fr_fr", language("Français")));

        assertEquals(List.of("fr_fr", "de_de", "en_us"), TestLookups.getValues(ClientLookups.getLanguages(languages, "fr_fr")));
        // The language of a resource pack that isn't active anymore
        assertEquals(List.of("de_de", "en_us", "fr_fr"), TestLookups.getValues(ClientLookups.getLanguages(languages, "tlh_aa")));
    }

    private static LanguageInfo language(String name) {
        return new LanguageInfo("Region", name, false);
    }

    @Test
    void offersResourcePacksOfTheMenuSortedByTitle() {
        PackRepository repository = new PackRepository(packs -> {
            packs.accept(pack("file/b.zip", Component.literal("b.zip")));
            packs.accept(pack("vanilla", Component.literal("Default")));
            packs.accept(pack("file/A.zip", Component.literal("A.zip")));
            packs.accept(pack("somemod", Component.translatable("pack.name.fabricMod", "Some Mod")));
            packs.accept(pack("somemod_programmer_art", Component.translatable("pack.name.fabricMod.subPack", "Some Mod", "Programmer Art")));
        });
        repository.reload();

        assertEquals(List.of(new ParameterLookup.Entry("file/A.zip", "A.zip"), new ParameterLookup.Entry("file/b.zip", "b.zip"), new ParameterLookup.Entry("vanilla", "Default")), ClientLookups.getResourcePacks(repository));
    }

    private static Pack pack(String id, Component title) {
        return new Pack(new PackLocationInfo(id, title, PackSource.DEFAULT, Optional.empty()), null, null, new PackSelectionConfig(false, Pack.Position.TOP, false));
    }

    @Test
    void dimensionsOfMinecraftComeFirst() {
        ResourceKey<Level> moon = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("amod", "moon"));

        assertEquals(List.of("minecraft:overworld", "minecraft:the_end", "minecraft:the_nether", "amod:moon"), TestLookups.getValues(ClientLookups.getNamedEntries(List.of(moon, Level.END, Level.NETHER, Level.OVERWORLD), LevelNames::getDimensionName)));
    }

}
