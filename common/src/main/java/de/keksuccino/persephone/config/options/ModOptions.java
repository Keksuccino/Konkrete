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
 *
 *     public final Option<Corner> corner = this.hud.option("corner", Corner.TOP_LEFT);
 *     // The step turns it into a slider in config screens
 *     public final Option<Float> opacity = this.hud.define("opacity", 0.8F).range(0.0F, 1.0F, 0.05F).create();
 *     // Was called "size" and part of the general section in older versions of the mod
 *     public final Option<Integer> scale = this.hud.define("scale", 2).range(1, 8, 1).renamedFrom("general", "size").create();
 *
 *     public ExampleOptions(Path configDirectory) {
 *         // Older versions of the mod used the Config class of Konkrete, so the second file gets converted if it exists
 *         super(configDirectory.resolve("examplemod").resolve("options.json"), configDirectory.resolve("examplemod").resolve("options.txt"));
 *     }
 *
 * }
 *
 * ExampleOptions options = new ExampleOptions(Services.PLATFORM.getConfigDirectory());
 * options.opacity.onChange(ClientExecutor.INSTANCE, opacity -> hud.setOpacity(opacity));
 * options.opacity.setValue(0.5F);
 * }</pre>
 *
 * <p>Create only one instance and keep it. To read the file again, use {@link #reload()}, which keeps all listeners.
 * Use the ID of the mod in the path of the file, so it never is the file of another mod. The class also works on dedicated servers.</p>
 *
 * <p>Changes get written to the file right away and in the thread that made them. If the file can't get written, for example because it is read-only, the options keep their new values until the game closes.</p>
 *
 * <p>Options that don't exist in the class anymore stay in the file, so nobody loses them by trying out another version of the mod.
 * {@link de.keksuccino.persephone.config.gui.ConfigScreen} can show the options to players.</p>
 */
public abstract class ModOptions extends JsonConfig {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Map<Path, String> FILE_OWNERS = new ConcurrentHashMap<>();

    private final ChangeNotifier changeNotifier = new ChangeNotifier();

    protected ModOptions(@NotNull Path file) {
        this(file, null);
    }

    /**
     * @param legacyFile A file of Konkrete's {@code Config} class that gets converted if the new file doesn't exist yet. Its categories become the sections.
     *                   Options get found by their key even if they had another category in the old file.
     */
    protected ModOptions(@NotNull Path file, @Nullable Path legacyFile) {
        this(file, legacyFile, DEFAULT_GSON);
    }

    /**
     * @param gson For options with types that need a type adapter, see {@link JsonConfig#JsonConfig(Path, Path, Gson)}.
     */
    protected ModOptions(@NotNull Path file, @Nullable Path legacyFile, @NotNull Gson gson) {
        super(file, legacyFile, gson);
        String owner = this.getClass().getName();
        String otherOwner = FILE_OWNERS.putIfAbsent(this.getFile(), owner);
        if (otherOwner != null && !otherOwner.equals(owner)) {
            LOGGER.warn("[PERSEPHONE] {} and {} both store their options in {}. Options with the same name will overwrite each other. Every mod should use its own file.", otherOwner, owner, this.getFile());
        }
    }

    @NotNull
    @Override
    public OptionSection section(@NotNull String name) {
        return new OptionSection(this, super.section(name).getName());
    }

    /**
     * Declares an option without a section and without limits, and infers its type from the default value.
     */
    @NotNull
    @Override
    public <T> Option<T> option(@NotNull String key, @NotNull T defaultValue) {
        return this.define(key, defaultValue).create();
    }

    /**
     * Declares an option without a section and without limits, and with an explicit type. Lists and other types with parameters need this, with a type from a Gson TypeToken.
     */
    @NotNull
    @Override
    public <T> Option<T> option(@NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        return this.define(key, type, defaultValue).create();
    }

    /**
     * Starts to declare an option without a section that has limits or got renamed.
     */
    @NotNull
    public <T> OptionBuilder<T> define(@NotNull String key, @NotNull T defaultValue) {
        return this.define(key, defaultValue.getClass(), defaultValue);
    }

    /**
     * Starts to declare an option without a section that has limits or got renamed, with an explicit type.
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
     * Reads the file again and tells the listeners which options changed. Changes that couldn't be saved are gone after that.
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
