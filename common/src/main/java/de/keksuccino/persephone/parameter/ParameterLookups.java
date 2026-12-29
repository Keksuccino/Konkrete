package de.keksuccino.persephone.parameter;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The lists that parameters get their suggestions from. Mods can add their own ones:
 *
 * <pre>{@code
 * public static final Identifier QUESTS = Identifier.fromNamespaceAndPath("mymod", "quests");
 *
 * ParameterLookups.register(QUESTS, context -> Quests.getAll().stream().map(quest -> new ParameterLookup.Entry(quest.id(), quest.title())).toList());
 * Parameter QUEST = Parameter.builder("quest", ParameterType.LOOKUP).lookup(QUESTS).build();
 * }</pre>
 */
public final class ParameterLookups {

    /**
     * The elements of the layout in the editor. Only the mod that has the layouts knows them, so Persephone doesn't register this one, and it has no entries without such a mod.
     * It has to respect {@link Parameter#getElementKinds()}.
     */
    public static final Identifier ELEMENTS = id("elements");
    /** The time zone of the computer, which is called {@link #SYSTEM_TIME_ZONE}, and all others the computer knows. */
    public static final Identifier TIME_ZONES = id("time_zones");
    public static final String SYSTEM_TIME_ZONE = "system";
    public static final Identifier ITEMS = id("items");
    public static final Identifier GAME_RULES = id("game_rules");
    public static final Identifier MODS = id("mods");
    public static final Identifier LOCALIZATION_KEYS = id("localization_keys");
    /** The names from {@code options.txt}. Only on the client, like all of the following ones. */
    public static final Identifier MINECRAFT_OPTIONS = id("minecraft_options");
    public static final Identifier KEYBINDS = id("keybinds");
    /** The server list of the player. */
    public static final Identifier SERVERS = id("servers");
    /** The names of all worlds in the saves folder. */
    public static final Identifier WORLDS = id("worlds");
    /** The command storages that something used since the current world got opened, like the suggestions of {@code /data}. Servers never tell theirs, so it only has entries in local worlds. */
    public static final Identifier NBT_STORAGES = id("nbt_storages");

    private static final Map<Identifier, ParameterLookup> LOOKUPS = new ConcurrentHashMap<>();

    private ParameterLookups() {
    }

    @NotNull
    private static Identifier id(@NotNull String name) {
        return Identifier.fromNamespaceAndPath("persephone", name);
    }

    /**
     * @throws IllegalStateException If there already is a lookup with that ID.
     */
    public static void register(@NotNull Identifier id, @NotNull ParameterLookup lookup) {
        if (LOOKUPS.putIfAbsent(id, Objects.requireNonNull(lookup)) != null) throw new IllegalStateException("[PERSEPHONE] A lookup with the ID '" + id + "' is already registered!");
    }

    @Nullable
    public static ParameterLookup get(@NotNull Identifier id) {
        return LOOKUPS.get(id);
    }

}
