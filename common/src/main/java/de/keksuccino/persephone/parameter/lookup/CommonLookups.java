package de.keksuccino.persephone.parameter.lookup;

import de.keksuccino.persephone.parameter.ParameterLookup;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.text.Translations;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * The {@link ParameterLookups} that work on the client and on dedicated servers. The others are in {@link ClientLookups}.
 */
@ApiStatus.Internal
public final class CommonLookups {

    /** What everything with a time zone calls the one of the computer. */
    private static final String SYSTEM_TIME_ZONE = "system";

    private CommonLookups() {
    }

    /**
     * Gets called by Persephone while the game starts, never call this yourself.
     */
    public static void registerAll() {
        ParameterLookups.register(ParameterLookups.TIME_ZONES, context -> getTimeZones());
        ParameterLookups.register(ParameterLookups.ITEMS, context -> getItems());
        ParameterLookups.register(ParameterLookups.GAME_RULES, context -> getGameRules());
        ParameterLookups.register(ParameterLookups.MODS, context -> getMods());
        ParameterLookups.register(ParameterLookups.LOCALIZATION_KEYS, context -> getLocalizationKeys());
    }

    @NotNull
    static List<ParameterLookup.Entry> getTimeZones() {
        List<ParameterLookup.Entry> entries = new ArrayList<>();
        entries.add(new ParameterLookup.Entry(SYSTEM_TIME_ZONE, Translations.getName("persephone.lookups.time_zones.system", SYSTEM_TIME_ZONE)));
        ZoneId.getAvailableZoneIds().stream().sorted().map(ParameterLookup.Entry::of).forEach(entries::add);
        return entries;
    }

    @NotNull
    private static List<ParameterLookup.Entry> getItems() {
        List<ParameterLookup.Entry> entries = new ArrayList<>(BuiltInRegistries.ITEM.size());
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR) entries.add(new ParameterLookup.Entry(BuiltInRegistries.ITEM.getKey(item).toString(), Component.translatable(item.getDescriptionId()).getString()));
        }
        return entries;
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
