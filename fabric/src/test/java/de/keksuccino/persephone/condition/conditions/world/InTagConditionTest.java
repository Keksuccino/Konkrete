package de.keksuccino.persephone.condition.conditions.world;

import com.mojang.serialization.Lifecycle;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class InTagConditionTest {

    private static Registry<String> registry;

    /**
     * Has an oak log and dirt. Only the log is in the tag "logs".
     */
    @BeforeAll
    static void createRegistry() {
        ResourceKey<Registry<String>> key = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("persephone_test", "tagged"));
        MappedRegistry<String> tagged = new MappedRegistry<>(key, Lifecycle.stable());
        Holder<String> log = tagged.register(ResourceKey.create(key, Identifier.withDefaultNamespace("oak_log")), "log", RegistrationInfo.BUILT_IN);
        tagged.register(ResourceKey.create(key, Identifier.withDefaultNamespace("dirt")), "dirt", RegistrationInfo.BUILT_IN);
        tagged.bindTags(Map.of(TagKey.create(key, Identifier.withDefaultNamespace("logs")), List.of(log)));
        registry = tagged.freeze();
    }

    @ParameterizedTest
    @CsvSource({"minecraft:oak_log, minecraft:logs", "oak_log, logs", "oak_log, #logs", "' oak_log ', ' #minecraft:logs '"})
    void findsEntriesOfTags(String key, String tag) {
        assertTrue(InTagCondition.isInTag(registry, key, tag));
    }

    @ParameterizedTest
    @CsvSource({"dirt, logs", "oak_log, mymod:logs", "mymod:oak_log, logs", "oak_log, ''", "'', logs", "oak_log, #", "oak_log, ##logs", "not an id, logs", "oak_log, not an id"})
    void everythingElseIsNotInTheTag(String key, String tag) {
        assertFalse(InTagCondition.isInTag(registry, key, tag));
    }

}
