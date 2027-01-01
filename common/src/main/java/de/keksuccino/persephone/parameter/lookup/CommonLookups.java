package de.keksuccino.persephone.parameter.lookup;

import de.keksuccino.persephone.parameter.ParameterLookup;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.text.Translations;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * The {@link ParameterLookups} that work on the client and on dedicated servers. The others are in {@link ClientLookups}.
 */
@ApiStatus.Internal
public final class CommonLookups {

    private static final String VANILLA_PREFIX = Identifier.DEFAULT_NAMESPACE + Identifier.NAMESPACE_SEPARATOR;
    /** For long lists of IDs. The ones of Minecraft come first, because everybody knows them, so the first entry also is a good value to start with. Everything else is alphabetical. */
    static final Comparator<ParameterLookup.Entry> BY_ID = Comparator.comparing((ParameterLookup.Entry entry) -> !entry.value().startsWith(VANILLA_PREFIX)).thenComparing(ParameterLookup.Entry::value);

    private CommonLookups() {
    }

    /**
     * Gets called by Persephone while the game starts, never call this yourself.
     */
    public static void registerAll() {
        ParameterLookups.register(ParameterLookups.TIME_ZONES, CommonLookups::getTimeZones);
        ParameterLookups.register(ParameterLookups.ITEMS, () -> getRegistryEntries(BuiltInRegistries.ITEM, Item::getDescriptionId, Set.of(Items.AIR)));
        ParameterLookups.register(ParameterLookups.BLOCKS, () -> getRegistryEntries(BuiltInRegistries.BLOCK, Block::getDescriptionId, Set.of(Blocks.AIR, Blocks.CAVE_AIR, Blocks.VOID_AIR)));
        ParameterLookups.register(ParameterLookups.ITEM_TAGS, () -> getTags(BuiltInRegistries.ITEM));
        ParameterLookups.register(ParameterLookups.BLOCK_TAGS, () -> getTags(BuiltInRegistries.BLOCK));
        ParameterLookups.register(ParameterLookups.ENTITY_TYPES, () -> getRegistryEntries(BuiltInRegistries.ENTITY_TYPE, EntityType::getDescriptionId, Set.of()));
        ParameterLookups.register(ParameterLookups.EFFECTS, () -> getRegistryEntries(BuiltInRegistries.MOB_EFFECT, MobEffect::getDescriptionId, Set.of()));
        ParameterLookups.register(ParameterLookups.GAME_RULES, CommonLookups::getGameRules);
        ParameterLookups.register(ParameterLookups.MODS, CommonLookups::getMods);
        ParameterLookups.register(ParameterLookups.LOCALIZATION_KEYS, CommonLookups::getLocalizationKeys);
    }

    @NotNull
    static List<ParameterLookup.Entry> getTimeZones() {
        List<ParameterLookup.Entry> entries = new ArrayList<>();
        entries.add(new ParameterLookup.Entry(ParameterLookups.SYSTEM_TIME_ZONE, Translations.getName("persephone.lookups.time_zones.system", ParameterLookups.SYSTEM_TIME_ZONE)));
        ZoneId.getAvailableZoneIds().stream().sorted().map(ParameterLookup.Entry::of).forEach(entries::add);
        return entries;
    }

    /**
     * @param translationKey Returns the translation key for the name of a value.
     * @param ignored The values that shouldn't be in the list.
     */
    @NotNull
    static <T> List<ParameterLookup.Entry> getRegistryEntries(@NotNull Registry<T> registry, @NotNull Function<T, String> translationKey, @NotNull Set<T> ignored) {
        return registry.entrySet().stream().filter(entry -> !ignored.contains(entry.getValue())).map(entry -> {
            Identifier id = entry.getKey().identifier();
            return new ParameterLookup.Entry(id.toString(), Translations.getName(translationKey.apply(entry.getValue()), id.getPath()));
        }).sorted(BY_ID).toList();
    }

    @NotNull
    static List<ParameterLookup.Entry> getTags(@NotNull Registry<?> registry) {
        // Minecraft has no names for its tags, but the mod loaders translate the ones that mods share, and other mods use the same keys, like "tag.item.c.tools"
        String translationPrefix = "tag." + registry.key().identifier().getPath();
        return registry.getTags().map(tag -> {
            Identifier id = tag.key().location();
            return new ParameterLookup.Entry(id.toString(), Objects.requireNonNullElse(Translations.find(Util.makeDescriptionId(translationPrefix, id)), id.toString()));
        }).sorted(BY_ID).toList();
    }

    @NotNull
    private static List<ParameterLookup.Entry> getGameRules() {
        return BuiltInRegistries.GAME_RULE.entrySet().stream().map(entry -> {
            Identifier id = entry.getKey().identifier();
            // People know the ones of Minecraft without namespace, because that's how commands show them
            String name = id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) ? id.getPath() : id.toString();
            return new ParameterLookup.Entry(name, Translations.getName(entry.getValue().getDescriptionId(), id.getPath()));
        }).sorted((first, second) -> first.value().compareTo(second.value())).toList();
    }

    @NotNull
    private static List<ParameterLookup.Entry> getMods() {
        return Services.PLATFORM.getLoadedMods().stream().map(mod -> new ParameterLookup.Entry(mod.id(), mod.name())).toList();
    }

    @NotNull
    private static List<ParameterLookup.Entry> getLocalizationKeys() {
        return Translations.getKeys().stream().sorted().map(key -> new ParameterLookup.Entry(key, Component.translatable(key).getString())).toList();
    }

}
