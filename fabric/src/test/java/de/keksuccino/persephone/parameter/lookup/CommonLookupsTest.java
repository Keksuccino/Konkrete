package de.keksuccino.persephone.parameter.lookup;

import com.mojang.serialization.Lifecycle;
import de.keksuccino.persephone.parameter.ParameterLookups;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import org.junit.jupiter.api.Test;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommonLookupsTest {

    private static final ResourceKey<Registry<String>> THINGS = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("persephone_test", "things"));

    @Test
    void offersAllTimeZonesAfterTheOneOfTheSystem() {
        List<String> values = TestLookups.getValues(CommonLookups.getTimeZones());
        assertEquals("system", values.getFirst());
        List<String> zones = values.subList(1, values.size());
        assertEquals(ZoneId.getAvailableZoneIds().stream().sorted().toList(), zones);
        for (String zone : zones) assertDoesNotThrow(() -> ZoneId.of(zone), zone);
    }

    @Test
    void offersEverythingInTheRegistriesExceptForAir() {
        assertOffers(ParameterLookups.ITEMS, BuiltInRegistries.ITEM, "minecraft:stone", Set.of("minecraft:air"));
        assertOffers(ParameterLookups.BLOCKS, BuiltInRegistries.BLOCK, "minecraft:stone", Set.of("minecraft:air", "minecraft:cave_air", "minecraft:void_air"));
        assertOffers(ParameterLookups.ENTITY_TYPES, BuiltInRegistries.ENTITY_TYPE, "minecraft:pig", Set.of());
        assertOffers(ParameterLookups.EFFECTS, BuiltInRegistries.MOB_EFFECT, "minecraft:poison", Set.of());
    }

    private static void assertOffers(Identifier lookup, Registry<?> registry, String example, Set<String> missing) {
        List<String> values = TestLookups.getValues(lookup);
        assertTrue(values.contains(example), example);
        assertEquals(registry.keySet().stream().map(Identifier::toString).filter(id -> !missing.contains(id)).sorted().toList(), values);
        assertEquals(registry.size() - missing.size(), values.size());
    }

    @Test
    void valuesWithoutTranslationHaveAReadableName() {
        MappedRegistry<String> registry = createRegistry("big_thing");
        String name = CommonLookups.getRegistryEntries(registry, value -> "persephone_test.missing." + value, Set.of()).getFirst().displayName();
        assertFalse(name.contains("persephone_test.missing"), name);
    }

    @Test
    void thereAreNoTagsBeforeDataPacksGetLoaded() {
        assertEquals(List.of(), TestLookups.getValues(ParameterLookups.BLOCK_TAGS));
        assertEquals(List.of(), TestLookups.getValues(ParameterLookups.ITEM_TAGS));
    }

    @Test
    void tagsOfMinecraftComeFirst() {
        MappedRegistry<String> registry = createRegistry("thing");
        List<Holder<String>> things = List.of(registry.wrapAsHolder("thing"));
        registry.prepareTagReload(new TagLoader.LoadResult<>(THINGS, Map.of(tag("zoo:a"), things, tag("c:tools/big"), things, tag("minecraft:b"), things, tag("minecraft:a"), things))).apply();

        assertEquals(List.of("minecraft:a", "minecraft:b", "c:tools/big", "zoo:a"), TestLookups.getValues(CommonLookups.getTags(registry)));
    }

    private static TagKey<String> tag(String id) {
        return TagKey.create(THINGS, Identifier.parse(id));
    }

    private static MappedRegistry<String> createRegistry(String value) {
        MappedRegistry<String> registry = new MappedRegistry<>(THINGS, Lifecycle.stable());
        Registry.register(registry, Identifier.fromNamespaceAndPath("persephone_test", value), value);
        registry.freeze();
        return registry;
    }

}
