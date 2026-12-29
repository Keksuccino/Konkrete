package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.text.Translations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Groups things in lists where people can pick one, see {@link Describable}. All kinds of things share these categories, so every category has the same name and icon everywhere.
 *
 * <pre>{@code
 * public static final Category QUESTS = Category.register("mymod_quests", "mymod.categories.quests", "swords");
 * }</pre>
 */
public final class Category {

    private static final Map<String, Category> CATEGORIES = new ConcurrentHashMap<>();

    public static final Category PLAYER = registerBuiltIn("player", "person");
    public static final Category WORLD = registerBuiltIn("world", "public");
    public static final Category SERVER = registerBuiltIn("server", "dns");
    /** Screens and everything else about the GUI. */
    public static final Category GUI = registerBuiltIn("gui", "web_asset");
    /** Mouse, keyboard and keybinds. */
    public static final Category INPUT = registerBuiltIn("input", "keyboard");
    public static final Category AUDIO = registerBuiltIn("audio", "volume_up");
    public static final Category VIDEO = registerBuiltIn("video", "movie");
    public static final Category ANIMATION = registerBuiltIn("animation", "animation");
    public static final Category FILES = registerBuiltIn("files", "folder");
    /** Chat and commands. */
    public static final Category CHAT = registerBuiltIn("chat", "chat");
    public static final Category NETWORK = registerBuiltIn("network", "language");
    /** The date and time of the real world. */
    public static final Category REALTIME = registerBuiltIn("realtime", "schedule");
    /** The game itself, its mods and the computer. */
    public static final Category SYSTEM = registerBuiltIn("system", "memory");
    public static final Category ADVANCED = registerBuiltIn("advanced", "tune");
    /** For everything that fits nowhere else. Lists show it last. */
    public static final Category OTHER = registerBuiltIn("other", "more_horiz");

    private final String identifier;
    private final String localizationKey;
    private final String iconName;

    private Category(@NotNull String identifier, @NotNull String localizationKey, @NotNull String iconName) {
        this.identifier = DescribableRegistry.checkIdentifier("category", identifier);
        this.localizationKey = Objects.requireNonNull(localizationKey);
        this.iconName = Objects.requireNonNull(iconName);
    }

    @NotNull
    private static Category registerBuiltIn(@NotNull String identifier, @NotNull String iconName) {
        return register(identifier, "persephone.categories." + identifier, iconName);
    }

    /**
     * Adds a category, which stays until the game closes. Do this once while the game starts, for example in a constant, and only if none of the existing categories fits.
     *
     * @param identifier Has to be unique across all mods, so it should start with the ID of the mod. Can only have the characters {@code a-z}, {@code 0-9}, {@code _} and {@code -}.
     * @param localizationKey The complete key of the name. Nothing gets added to it, so there is no {@code .name} at the end like in other keys. Without a translation, the name is a readable version of
     *                        the identifier.
     * @param iconName See {@link #getIconName()}.
     * @throws IllegalArgumentException If the identifier has other characters.
     * @throws IllegalStateException If there already is a category with that identifier.
     */
    @NotNull
    public static Category register(@NotNull String identifier, @NotNull String localizationKey, @NotNull String iconName) {
        Category category = new Category(identifier, localizationKey, iconName);
        if (CATEGORIES.putIfAbsent(identifier, category) != null) throw new IllegalStateException("[PERSEPHONE] A category with the identifier '" + identifier + "' is already registered!");
        return category;
    }

    @Nullable
    public static Category get(@NotNull String identifier) {
        return CATEGORIES.get(identifier);
    }

    /**
     * @return A new list in no particular order.
     */
    @NotNull
    public static List<Category> getAll() {
        return new ArrayList<>(CATEGORIES.values());
    }

    @NotNull
    public String getIdentifier() {
        return this.identifier;
    }

    @NotNull
    public String getLocalizationKey() {
        return this.localizationKey;
    }

    /**
     * The localized name.
     */
    @NotNull
    public String getDisplayName() {
        return Translations.getName(this.localizationKey, this.identifier);
    }

    /**
     * The name of one of the {@link de.keksuccino.persephone.rendering.icon.MaterialIcons}, which {@code MaterialIcons.FONT.get(name)} returns. It is only a name, because icons don't exist on dedicated servers.
     */
    @NotNull
    public String getIconName() {
        return this.iconName;
    }

    @Override
    @NotNull
    public String toString() {
        return this.identifier;
    }

}
