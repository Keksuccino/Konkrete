package de.keksuccino.persephone.config.options;

import com.google.gson.Gson;
import de.keksuccino.persephone.config.JsonConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extend this class to declare all options of a mod in one place. Everything else happens on its own: Declared options get loaded, missing ones get added to the file, and changes get saved.
 *
 * <pre>{@code
 * public final class ExampleOptions extends ModOptions {
 *
 *     // Java creates fields from top to bottom, so the sections have to come first
 *     public final OptionSection general = this.section("general");
 *     public final OptionSection hud = this.section("hud");
 *
 *     public final Option<Boolean> showWelcomeMessage = this.general.option("show_welcome_message", true);
 *     public final Option<String> welcomeMessage = this.general.define("welcome_message", "Hello!").limits(text -> text.isBlank() ? null : text).create();
 *     public final Option<Integer> maxMessages = this.general.define("max_messages", 100).range(1, 10_000).create();
 *     // Lists and maps need their type
 *     public final Option<List<String>> hiddenPlayers = this.general.option("hidden_players", new TypeToken<List<String>>() {}.getType(), List.of());
 *
 *     public final Option<Corner> corner = this.hud.option("corner", Corner.TOP_LEFT);
 *     // The step turns it into a slider in config screens
 *     public final Option<Float> opacity = this.hud.define("opacity", 0.8F).range(0.0F, 1.0F, 0.05F).create();
 *     // Was called "size" and part of the general section in older versions of the mod
 *     public final Option<Integer> scale = this.hud.define("scale", 2).range(1, 8, 1).renamedFrom("general", "size").create();
 *
 *     public ExampleOptions(Path configDirectory) {
 *         // Older versions of the mod used the Config class of Konkrete, so the second file gets converted and then deleted if it exists
 *         super(configDirectory.resolve("examplemod").resolve("options.json"), configDirectory.resolve("examplemod").resolve("options.txt"));
 *     }
 *
 * }
 *
 * ExampleOptions options = new ExampleOptions(Services.PLATFORM.getConfigDirectory());
 * // Listeners only get called for changes, so the loaded value has to be applied once
 * hud.setOpacity(options.opacity.getValue());
 * options.opacity.onChange(ClientExecutor.INSTANCE, opacity -> hud.setOpacity(opacity));
 * options.opacity.setValue(0.5F);
 * }</pre>
 *
 * <p>Create only one instance and keep it. To read the file again, use {@link #reload()}, which keeps all listeners. Use the ID of the mod in the path of the file, so it never is the file of another
 * mod. The class also works on dedicated servers.</p>
 *
 * <p>Changes get written to the file right away and in the thread that made them. If the file can't get written, for example because it is read-only, the options keep their new values until the game
 * closes.</p>
 *
 * <p>Options that don't exist in the class anymore stay in the file, so nobody loses them by trying out another version of the mod. {@link de.keksuccino.persephone.config.gui.ConfigScreen} can show
 * the options to players.</p>
 *
 * <p>This is only for options. {@link JsonConfig} has an overview of the right classes for everything else that has to be saved.</p>
 */
public abstract class ModOptions extends JsonConfig {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Map<Path, String> FILE_OWNERS = new ConcurrentHashMap<>();

    private final ChangeNotifier changeNotifier = new ChangeNotifier();

    /**
     * @param file Doesn't have to exist yet. It gets created with its directories when the first option gets declared.
     */
    protected ModOptions(@NotNull Path file) {
        this(file, null);
    }

    /**
     * For mods that used Konkrete's {@code Config} class before.
     *
     * @param file Doesn't have to exist yet. It gets created with its directories.
     * @param legacyFile A file of Konkrete's {@code Config} class, or {@code null} if there is none. If the new file doesn't exist yet, the old one gets converted, and its categories become the
     *                   sections. After that, <b>the old file gets deleted</b>, except if some of its lines couldn't get read. Options get found by their key even if they had another category in the
     *                   old file.
     */
    protected ModOptions(@NotNull Path file, @Nullable Path legacyFile) {
        this(file, legacyFile, DEFAULT_GSON);
    }

    /**
     * For options with types that need a type adapter.
     *
     * @param legacyFile A file of Konkrete's {@code Config} class that gets converted and <b>then deleted</b>, see {@link #ModOptions(Path, Path)}. {@code null} if there is none.
     * @param gson See {@link JsonConfig#JsonConfig(Path, Path, Gson)}.
     */
    protected ModOptions(@NotNull Path file, @Nullable Path legacyFile, @NotNull Gson gson) {
        super(file, legacyFile, gson);
        String owner = this.getClass().getName();
        String otherOwner = FILE_OWNERS.putIfAbsent(this.getFile(), owner);
        if (otherOwner != null && !otherOwner.equals(owner)) {
            LOGGER.warn("[PERSEPHONE] {} and {} both store their options in {}. Options with the same name will overwrite each other. Every mod should use its own file.", otherOwner, owner, this.getFile());
        }
    }

    /**
     * Returns a section, which groups related options under a name in the file. Declare the options with the methods of the returned object, like {@link OptionSection#option(String, Object)}. In a
     * config screen, a section can be a tab.
     */
    @NotNull
    @Override
    public OptionSection section(@NotNull String name) {
        return new OptionSection(this, super.section(name).getName());
    }

    /**
     * Declares an option without limits, outside of all sections. Good for booleans, numbers, texts, enums and own classes. To add limits, use {@link #define(String, Object)}.
     *
     * <p><b>Lists, maps and other types with parameters don't work here</b>, because the default value alone doesn't tell the type of their entries. Use {@link #option(String, Type, Object)} for
     * them, and also for values that can be of another class than the default, like an {@code InetAddress}.</p>
     *
     * @throws IllegalArgumentException If the key is blank or already declared, if the default is a list, a map or something else with type parameters, or if it can't get stored as JSON
     *         and read again.
     */
    @NotNull
    @Override
    public <T> Option<T> option(@NotNull String key, @NotNull T defaultValue) {
        return this.define(key, defaultValue).create();
    }

    /**
     * Declares an option without limits, but with a certain type, outside of all sections. Lists, maps and other types with parameters need this. To add limits, use
     * {@link #define(String, Type, Object)}.
     *
     * @param type Comes from a Gson {@link com.google.gson.reflect.TypeToken}, like {@code new TypeToken<List<String>>() {}.getType()}.
     * @throws IllegalArgumentException If the key is blank or already declared, or if the default can't get stored as JSON and read again.
     */
    @NotNull
    @Override
    public <T> Option<T> option(@NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        return this.define(key, type, defaultValue).create();
    }

    /**
     * For options outside of all sections that need limits or had another name in older versions of the mod. All other ones are easier with {@link #option(String, Object)}.
     *
     * <p><b>Lists, maps and other types with parameters don't work here</b>, because the default value alone doesn't tell the type of their entries. Use {@link #define(String, Type, Object)} for
     * them, and also for values that can be of another class than the default, like an {@code InetAddress}.</p>
     *
     * @return A builder. The option doesn't exist before {@link OptionBuilder#create()} gets called on it.
     * @throws IllegalArgumentException If the key is blank, or if the default is a list, a map or something else with type parameters.
     */
    @NotNull
    public <T> OptionBuilder<T> define(@NotNull String key, @NotNull T defaultValue) {
        return this.define(key, getOptionType(null, key, defaultValue), defaultValue);
    }

    /**
     * For lists, maps and other types with parameters outside of all sections that need limits or had another name in older versions of the mod. All other ones are easier with
     * {@link #option(String, Type, Object)}.
     *
     * @param type Comes from a Gson {@link com.google.gson.reflect.TypeToken}, like {@code new TypeToken<List<String>>() {}.getType()}.
     * @return A builder. The option doesn't exist before {@link OptionBuilder#create()} gets called on it.
     */
    @NotNull
    public <T> OptionBuilder<T> define(@NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        return new OptionBuilder<>(this, null, key, type, defaultValue);
    }

    /**
     * @return All options that got declared so far, in the order of their declaration. Doesn't contain optional values.
     */
    @NotNull
    public List<Option<?>> getOptions() {
        List<Option<?>> options = new ArrayList<>();
        this.getRegisteredValues().forEach(value -> {
            if (value instanceof Option<?> option) options.add(option);
        });
        return options;
    }

    /**
     * Reads the file again, for example after someone edited it, and calls the listeners of all options that changed. Changes that couldn't get saved are gone after that.
     *
     * @return {@code false} if an old Konkrete file couldn't get converted, or if writing the defaults of missing options failed.
     */
    @Override
    public boolean reload() {
        boolean[] successful = new boolean[1];
        this.runChange(() -> successful[0] = super.reload());
        return successful[0];
    }

    /**
     * Players can still use their options while the file is read-only or the drive is full.
     */
    @Override
    protected boolean revertsFailedChanges() {
        return false;
    }

    // OptionSection can't use the inherited method itself
    @NotNull
    static Type getOptionType(@Nullable String section, @NotNull String key, @NotNull Object defaultValue) {
        return getTypeOfDefault(ValuePath.of(section, key), defaultValue);
    }

    @NotNull
    <T> Option<T> addOption(@NotNull Option<T> option) {
        this.addValue(option);
        if (this.hasUnsavedChanges()) this.save();
        return option;
    }

    void runChange(@NotNull Runnable change) {
        this.changeNotifier.runChange(change);
    }

    void addNotification(@NotNull Runnable notification) {
        this.changeNotifier.add(notification);
    }

}
