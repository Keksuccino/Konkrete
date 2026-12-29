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
 * ParameterLookups.register(QUESTS, () -> Quests.getAll().stream().map(quest -> new ParameterLookup.Entry(quest.id(), quest.title())).toList());
 * Parameter QUEST = Parameter.builder("quest", ParameterType.LOOKUP).lookup(QUESTS).build();
 * }</pre>
 */
public final class ParameterLookups {

    /**
     * All time zones that Java knows, like {@code Europe/Berlin}, and the one of the computer.<br>
     * The values work with {@link java.time.ZoneId#of(String)}, <b>except for the first one</b>, which is {@link #SYSTEM_TIME_ZONE}. Code that reads the value has to check for it before that.
     */
    public static final Identifier TIME_ZONES = id("time_zones");
    /**
     * The value that stands for the time zone of the computer in {@link #TIME_ZONES}. Java doesn't know it, so use {@link java.time.ZoneId#systemDefault()} for it. {@code ZoneId.of} would throw an
     * exception, and {@code TimeZone.getTimeZone} would return GMT.
     */
    public static final String SYSTEM_TIME_ZONE = "system";
    /** The IDs of all items except for air, like {@code minecraft:stone}. */
    public static final Identifier ITEMS = id("items");
    /** The names of all game rules, like {@code advance_time}. Only the ones of mods have a namespace in front, like {@code mymod:some_rule}. */
    public static final Identifier GAME_RULES = id("game_rules");
    /** The IDs of all loaded mods. */
    public static final Identifier MODS = id("mods");
    /** All translation keys, like {@code menu.singleplayer}. Has no entries on dedicated servers. */
    public static final Identifier LOCALIZATION_KEYS = id("localization_keys");
    /** The names of all options in {@code options.txt}, like {@code renderDistance}. Only exists on the client. */
    public static final Identifier MINECRAFT_OPTIONS = id("minecraft_options");
    /** The names of all keybinds, like {@code key.jump}. Only exists on the client. */
    public static final Identifier KEYBINDS = id("keybinds");
    /** The addresses of all servers in the server list of the player. Only exists on the client. */
    public static final Identifier SERVERS = id("servers");
    /**
     * The names of all worlds in the saves folder, the way players see them. That's not the name of the folder, so {@link de.keksuccino.persephone.level.LocalLevels#find(String)} doesn't work with them.
     * Compare them with the display names of {@link de.keksuccino.persephone.level.LocalLevels#getAll()} instead. Multiple worlds can have the same name. Only exists on the client.
     */
    public static final Identifier WORLDS = id("worlds");
    /**
     * The IDs of the command storages of the current world, like {@code mypack:points}. These are the ones that {@code /data} suggests. Minecraft loads them by their namespace, so the ones of
     * {@code mypack} are missing until something uses one of them for the first time after the world got opened. Servers never tell theirs, so it only has entries in local worlds. Only exists on the
     * client.
     */
    public static final Identifier NBT_STORAGES = id("nbt_storages");

    private static final Map<Identifier, ParameterLookup> LOOKUPS = new ConcurrentHashMap<>();

    private ParameterLookups() {
    }

    @NotNull
    private static Identifier id(@NotNull String name) {
        return Identifier.fromNamespaceAndPath("persephone", name);
    }

    /**
     * Adds a lookup, which stays registered until the game closes. Works at any time and in every thread, also after creating the parameters that use it.
     *
     * @throws IllegalStateException If there already is a lookup with that ID.
     */
    public static void register(@NotNull Identifier id, @NotNull ParameterLookup lookup) {
        if (LOOKUPS.putIfAbsent(id, Objects.requireNonNull(lookup)) != null) throw new IllegalStateException("[PERSEPHONE] A lookup with the ID '" + id + "' is already registered!");
    }

    /**
     * @return NULL if there is no lookup with that ID, for example on dedicated servers if it only exists on the client.
     */
    @Nullable
    public static ParameterLookup get(@NotNull Identifier id) {
        return LOOKUPS.get(id);
    }

}
