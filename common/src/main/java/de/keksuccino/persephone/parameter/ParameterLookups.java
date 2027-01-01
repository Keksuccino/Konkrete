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
     * {@link de.keksuccino.persephone.system.TimeZones#get(String)} reads the values. {@link java.time.ZoneId#of(String)} doesn't know the first one, which is {@link #SYSTEM_TIME_ZONE}.
     */
    public static final Identifier TIME_ZONES = id("time_zones");
    /**
     * The value that stands for the time zone of the computer in {@link #TIME_ZONES}. Java doesn't know it, so use {@link java.time.ZoneId#systemDefault()} for it. {@code ZoneId.of} would throw an
     * exception, and {@code TimeZone.getTimeZone} would return GMT.
     */
    public static final String SYSTEM_TIME_ZONE = "system";
    /** The IDs of all items except for air, like {@code minecraft:stone}. */
    public static final Identifier ITEMS = id("items");
    /** The IDs of all blocks except for the three kinds of air, like {@code minecraft:stone}. */
    public static final Identifier BLOCKS = id("blocks");
    /** The IDs of all item tags, like {@code minecraft:swords}, without the {@code #} that commands need. See {@link #BLOCK_TAGS} for when it has no entries. */
    public static final Identifier ITEM_TAGS = id("item_tags");
    /**
     * The IDs of all block tags, like {@code minecraft:logs}, without the {@code #} that commands need. Tags come from data packs, so on the client, the list has no entries until the player joins a
     * world for the first time. After leaving, it keeps the tags of that world until the player joins the next one. Dedicated servers know them as soon as they have started.
     */
    public static final Identifier BLOCK_TAGS = id("block_tags");
    /** The IDs of all entity types, like {@code minecraft:pig}. That's not only mobs, but everything that is an entity, like {@code minecraft:arrow} and {@code minecraft:player}. */
    public static final Identifier ENTITY_TYPES = id("entity_types");
    /** The IDs of all status effects, like {@code minecraft:poison}. */
    public static final Identifier EFFECTS = id("effects");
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
    /**
     * The names of all keyboard keys and mouse buttons, like {@code key.keyboard.g} and {@code key.mouse.left}. {@link de.keksuccino.persephone.input.KeyInput#isDown(String)} reads them. The name belongs to the position of
     * the key and the display name to the keyboard layout of the player, so {@code key.keyboard.y} shows up as "Z" on a German keyboard. Only exists on the client.
     */
    public static final Identifier KEYS = id("keys");
    /** The codes of all languages of the game, like {@code en_us}. The first one is the current language. Only exists on the client. */
    public static final Identifier LANGUAGES = id("languages");
    /**
     * The IDs of all resource packs that the player can see in the resource pack menu, no matter if they are active, like {@code file/Some Pack.zip}, {@code file/Some Folder} and
     * {@code programmer_art}. The display name is the title of the pack. The resources inside of mods are missing, because they are always active. Only exists on the client.
     */
    public static final Identifier RESOURCE_PACKS = id("resource_packs");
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
    /** The IDs of all biomes of the current world, like {@code minecraft:plains}. Has no entries while the player is in no world. Only exists on the client. */
    public static final Identifier BIOMES = id("biomes");
    /** The IDs of all dimensions of the current world, like {@code minecraft:the_nether}. While the player is in no world, it's the three of Minecraft. Only exists on the client. */
    public static final Identifier DIMENSIONS = id("dimensions");
    /**
     * The IDs of all structures of the current world, like {@code minecraft:village_plains}. Only exists on the client, but only the server knows them, so it has no entries while the player is in no
     * world, and on servers without Persephone. Other servers get asked when something needs the list for the first time after joining. So <b>it's empty that time</b>, and has its entries as soon as the
     * server answered. Local worlds always have them.
     */
    public static final Identifier STRUCTURES = id("structures");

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
