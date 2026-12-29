package de.keksuccino.persephone.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import de.keksuccino.persephone.file.FileBackups;
import de.keksuccino.persephone.file.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Saves single values with a type in a JSON file, for example the last opened tab or the position of a window. Changed values get saved right away.
 *
 * <p>There are different classes for different things that have to be saved:</p>
 * <ul>
 *     <li><b>The options of a mod:</b> {@link de.keksuccino.persephone.config.options.ModOptions}. It's a {@code JsonConfig} with limits, listeners, renamed options and a config screen.</li>
 *     <li><b>Everything else that a mod has only once:</b> this class.</li>
 *     <li><b>Objects that can exist many times</b>, like waypoints or the elements of a layout: {@link de.keksuccino.persephone.properties.Property} for their settings, and
 *     {@link de.keksuccino.persephone.properties.PropertiesParser} for the file. Nothing gets saved on its own there.</li>
 * </ul>
 *
 * <pre>{@code
 * private static final JsonConfig DATA = new JsonConfig(Services.PLATFORM.getConfigDirectory().resolve("mymod").resolve("data.json"));
 * private static final ConfigValue<String> LAST_TAB = DATA.option("last_tab", "general");
 * private static final ConfigValue<Integer> LAUNCHES = DATA.section("statistics").option("launches", 0);
 *
 * static {
 *     // Only needed once after defining all values, so the file also has their defaults
 *     DATA.save();
 * }
 *
 * openTab(LAST_TAB.getValue());
 * LAST_TAB.setValue("advanced");
 * }</pre>
 *
 * <ul>
 *     <li>Define every value only once and keep the object, for example in a constant. Defining the same key again throws an exception.</li>
 *     <li>The file only gets read in the constructor. If someone edits it while the game runs, the values stay the same until {@link #reload()}.</li>
 *     <li>Saving only writes the values that this object changed. So other edits in the file don't get lost, multiple objects can share one file, and values that nobody defined stay in it.</li>
 *     <li>If the file is damaged, all values start with their defaults. The file stays like it is until something gets saved. Then it gets a backup next to it and gets replaced.</li>
 *     <li>All methods work in every thread. The file gets written in the thread that changes a value, but reading values never has to wait for that.</li>
 * </ul>
 */
public class JsonConfig {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Used by all configs that don't get their own Gson. Use {@link Gson#newBuilder()} on it to only add type adapters. */
    public static final Gson DEFAULT_GSON = new GsonBuilder().setPrettyPrinting().create();
    // Serializes the read-merge-write cycle of all instances, so two instances sharing a file cannot lose each other's changes.
    private static final Object FILE_WRITE_LOCK = new Object();

    private final Path file;
    @Nullable
    private final Path legacyFile;
    protected final Gson gson;
    private final Map<ValuePath, ConfigValue<?>> registeredValues = new LinkedHashMap<>();
    private JsonObject values = new JsonObject();
    // Values this instance changed since the last successful save.
    private final Map<ValuePath, PendingChange> pendingChanges = new LinkedHashMap<>();
    // The sections of all values that got converted from the legacy file since the last (re)load, by their keys.
    private final Map<String, String> legacySections = new HashMap<>();
    private boolean dirty;
    private boolean migrationBlocked;
    private boolean migrationPending;

    /**
     * Creates a config without an old file, and reads its file right away. If the file doesn't exist yet, it gets created with its directories as soon as something gets saved.
     */
    public JsonConfig(@NotNull File file) {
        this(Objects.requireNonNull(file).toPath(), null);
    }

    /**
     * Creates a config that replaces an old file of Konkrete's {@code Config} class, and reads its file right away.
     *
     * @param legacyFile The old file, or {@code null} if there is none. If the new file doesn't exist yet, the old one gets converted and <b>then deleted</b>, see
     *                   {@link #JsonConfig(Path, Path, Gson)}.
     */
    public JsonConfig(@NotNull File file, @Nullable File legacyFile) {
        this(Objects.requireNonNull(file).toPath(), legacyFile != null ? legacyFile.toPath() : null);
    }

    /**
     * Creates a config without an old file, and reads its file right away. If the file doesn't exist yet, it gets created with its directories as soon as something gets saved.
     */
    public JsonConfig(@NotNull Path file) {
        this(file, null);
    }

    /**
     * Creates a config that replaces an old file of Konkrete's {@code Config} class, and reads its file right away.
     *
     * @param legacyFile The old file, or {@code null} if there is none. If the new file doesn't exist yet, the old one gets converted and <b>then deleted</b>, see
     *                   {@link #JsonConfig(Path, Path, Gson)}.
     */
    public JsonConfig(@NotNull Path file, @Nullable Path legacyFile) {
        this(file, legacyFile, DEFAULT_GSON);
    }

    /**
     * Creates a config with its own Gson, for example to store types that need a type adapter. Reads the file right away.
     *
     * @param file Doesn't have to exist yet. It gets created with its directories as soon as something gets saved.
     * @param legacyFile An old file of Konkrete's {@code Config} class, or {@code null} if the mod never used that class. If the new file doesn't exist yet, the values of the old one get converted
     *                   right away, and its categories become sections. After that, <b>the old file gets deleted</b>, except if some of its lines couldn't get read. If it can't get read at all, this
     *                   config doesn't save anything, so nothing of the old file gets lost.
     * @param gson If one of its adapters stores strings, enums, booleans or numbers as another JSON type, also override {@link #isCompatibleJsonType(JsonElement, Type)}.
     * @throws IllegalArgumentException If both paths are the same.
     */
    public JsonConfig(@NotNull Path file, @Nullable Path legacyFile, @NotNull Gson gson) {
        this.gson = Objects.requireNonNull(gson);
        this.file = normalize(file);
        this.legacyFile = legacyFile != null ? normalize(legacyFile) : null;
        if (this.file.equals(this.legacyFile)) throw new IllegalArgumentException("The JSON and legacy config paths must be different.");
        this.loadInitialValues();
    }

    /**
     * Returns a section, which groups values under a name in the file. The same key can exist in multiple sections. Define the values with the methods of the returned object, like
     * {@link ConfigSection#option(String, Object)}.
     *
     * <p>The section only shows up in the file when it has a value. Calling this again with the same name is fine. It returns a new object, but for the same section with the same values.</p>
     *
     * @throws IllegalArgumentException If the name is blank.
     */
    @NotNull
    public ConfigSection section(@NotNull String name) {
        return new ConfigSection(this, requireName(name, "section"));
    }

    /**
     * Defines a value with a default, outside of all sections. Good for numbers, booleans, texts, enums and own classes. Call this only once for every key and keep the returned object.
     *
     * <p><b>Lists, maps and other types with parameters don't work here</b>, because the default value alone doesn't tell the type of their entries. Use {@link #option(String, Type, Object)} for
     * them, and also for values that can be of another class than the default, like an {@code InetAddress}.</p>
     *
     * @param defaultValue The value until something else gets set, and also if the file has a value of the wrong type. It only gets written into the file by {@link #save()} or when any value changes.
     * @throws IllegalArgumentException If the key is blank or already defined, if the default is a list, a map or something else with type parameters, or if it can't get stored as JSON
     *         and read again.
     */
    @NotNull
    public <T> ConfigValue<T> option(@NotNull String key, @NotNull T defaultValue) {
        return this.option(null, key, defaultValue);
    }

    /**
     * Defines a value with a default and a certain type, outside of all sections. Lists, maps and other types with parameters need this, with a type from a Gson
     * {@link com.google.gson.reflect.TypeToken}:
     *
     * <pre>{@code
     * Type type = new TypeToken<List<String>>() {}.getType();
     * ConfigValue<List<String>> names = config.option("names", type, List.of());
     * }</pre>
     *
     * <p>Call this only once for every key and keep the returned object.</p>
     *
     * @param type Never use only the class of lists and maps, like {@code List.class}, because then whole numbers become decimal numbers after a restart. For own classes with parameters, the class
     *             is right if the Gson of this config has a type adapter for exactly that class.
     * @param defaultValue The value until something else gets set, and also if the file has a value of the wrong type. It only gets written into the file by {@link #save()} or when any value changes.
     * @throws IllegalArgumentException If the key is blank or already defined, or if the default can't get stored as JSON and read again.
     */
    @NotNull
    public <T> ConfigValue<T> option(@NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        return this.option(null, key, type, defaultValue);
    }

    /**
     * Defines a value without a default, outside of all sections. Good for things that can be missing, like the last joined server.
     *
     * <p>While nobody set it, {@link ConfigValue#getValueOrNull()} returns {@code null}, {@link ConfigValue#getValueOrDefault(Object)} returns the given fallback, and {@link ConfigValue#getValue()}
     * throws an exception. Setting it to {@code null} removes it again. Call this only once for every key and keep the returned object.</p>
     *
     * @throws IllegalArgumentException If the key is blank or already defined.
     */
    @NotNull
    public <T> ConfigValue<T> optional(@NotNull String key, @NotNull Class<T> type) {
        return this.optional(null, key, type);
    }

    /**
     * Defines a list, a map or another type with parameters as value without a default, outside of all sections. Everything else is the same as for {@link #optional(String, Class)}.
     *
     * @param type Comes from a Gson {@link com.google.gson.reflect.TypeToken}, see {@link #option(String, Type, Object)} for an example.
     * @throws IllegalArgumentException If the key is blank or already defined.
     */
    @NotNull
    public <T> ConfigValue<T> optional(@NotNull String key, @NotNull Type type) {
        return this.optional(null, key, type);
    }

    @NotNull
    <T> ConfigValue<T> option(@Nullable String section, @NotNull String key, @NotNull T defaultValue) {
        return this.option(section, key, getTypeOfDefault(ValuePath.of(section, key), defaultValue), defaultValue);
    }

    @NotNull
    <T> ConfigValue<T> option(@Nullable String section, @NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        return this.define(section, key, type, Objects.requireNonNull(defaultValue), true);
    }

    @NotNull
    <T> ConfigValue<T> optional(@Nullable String section, @NotNull String key, @NotNull Type type) {
        return this.define(section, key, type, null, false);
    }

    /**
     * Writes everything into the file that isn't in it yet. Call this once after defining all values, otherwise their defaults are not in the file until the first value changes. After that, nobody
     * has to call it, because changed values get saved on their own. {@link de.keksuccino.persephone.config.options.ModOptions} never needs it.
     *
     * <p>Subclasses can override this to save later: if they return {@code true} without calling this method, all changes stay pending until it gets called. It also runs for every changed value. If
     * it returns {@code false} then, the value goes back to the old one, except if {@link #revertsFailedChanges()} says something else.</p>
     *
     * @return {@code true} if everything is in the file, also if there was nothing to write. {@code false} if writing failed, which gets logged. The changes stay pending then.
     */
    public synchronized boolean save() {
        return this.saveDocument();
    }

    private synchronized boolean saveDocument() {
        if (this.migrationBlocked) {
            LOGGER.error("[PERSEPHONE] Refusing to write config {} because its legacy source {} could not be read.", this.file, this.legacyFile);
            return false;
        }
        if (!this.dirty && Files.exists(this.file)) {
            this.finishMigration();
            return true;
        }
        if (!this.writeDocument()) return false;
        this.dirty = false;
        this.pendingChanges.clear();
        this.finishMigration();
        return true;
    }

    /**
     * If a value goes back to its old one when a change can't be saved. Otherwise, it keeps the new one until the config gets reloaded or the game closes, and the next change tries to save it again.
     */
    protected boolean revertsFailedChanges() {
        return true;
    }

    /**
     * Reads the file again, for example after someone edited it. All {@link ConfigValue}s stay valid and return the new values, and {@link ConfigValue#onValueChanged} gets called for the ones that
     * changed.
     *
     * <p>Changes that couldn't get saved are lost. Missing and invalid values go back to their default, which also gets written into the file. If the file is damaged, that happens with all values,
     * but it gets a backup first.</p>
     *
     * @return {@code false} if an old Konkrete file couldn't get converted, or if writing the missing defaults failed.
     */
    public synchronized boolean reload() {
        this.values = new JsonObject();
        this.pendingChanges.clear();
        this.legacySections.clear();
        this.dirty = false;
        this.migrationBlocked = false;
        this.migrationPending = false;
        this.loadInitialValues();
        for (ConfigValue<?> value : this.registeredValues.values()) {
            this.reloadValue(value);
        }
        if (this.migrationBlocked) return false;
        return !this.dirty || this.save();
    }

    /**
     * If there are changes that are not in the file yet, because saving them failed or gets delayed by a subclass, or because values got defined without calling {@link #save()} afterwards.
     */
    public synchronized boolean hasUnsavedChanges() {
        return this.dirty;
    }

    /**
     * @return All values that got defined so far, in the order of their definition.
     */
    @NotNull
    public synchronized List<ConfigValue<?>> getRegisteredValues() {
        return List.copyOf(this.registeredValues.values());
    }

    @NotNull
    public Path getFile() {
        return this.file;
    }

    @Nullable
    public Path getLegacyFile() {
        return this.legacyFile;
    }

    synchronized <T> void setValue(@NotNull ConfigValue<T> value, @NotNull T newValue) {
        ValuePath path = value.getPath();
        T limitedValue = value.limitValue(newValue);
        if (limitedValue == null) {
            LOGGER.warn("[PERSEPHONE] Ignoring a change of '{}' in config {}, because the new value isn't allowed.", path, this.file);
            return;
        }
        JsonElement serializedValue = this.serialize(limitedValue, value.getType(), path);
        JsonElement previousElement = getElement(this.values, path);
        T previousStoredValue = value.getStoredValue();
        // JSON numbers from the file get compared as doubles, which is wrong for floats and big longs. Everything that can be modified without replacing it, like lists, has to be compared as JSON,
        // because the stored value can be the same object as the new one.
        boolean unchanged = previousElement != null && (isSimpleValue(limitedValue) ? limitedValue.equals(previousStoredValue) : serializedValue.equals(previousElement));
        if (unchanged) {
            if (this.dirty || Files.notExists(this.file)) this.save();
            return;
        }

        T previousValue = value.getValueOrNull();
        PendingChange previousChange = this.pendingChanges.get(path);
        boolean wasDirty = this.dirty;
        this.changeElement(path, new PendingChange(serializedValue, false));
        value.setStoredValue(limitedValue);
        if (!this.save() && this.revertsFailedChanges()) {
            this.revertChange(path, previousElement, previousChange, wasDirty);
            value.setStoredValue(previousStoredValue);
            return;
        }
        if (!limitedValue.equals(previousValue) || limitedValue == previousStoredValue) value.onValueChanged(previousValue, limitedValue);
    }

    synchronized <T> void updateValue(@NotNull ConfigValue<T> value, @NotNull UnaryOperator<T> updater) {
        // Goes through the value itself, so subclasses that override its setter see this change too
        value.setValue(Objects.requireNonNull(updater.apply(value.getValue())));
    }

    synchronized <T> void removeValue(@NotNull ConfigValue<T> value) {
        ValuePath path = value.getPath();
        JsonElement previousElement = getElement(this.values, path);
        if (previousElement == null) return;
        T previousStoredValue = value.getStoredValue();
        T previousValue = value.getValueOrNull();
        PendingChange previousChange = this.pendingChanges.get(path);
        boolean wasDirty = this.dirty;
        this.changeElement(path, new PendingChange(null, false));
        value.setStoredValue(null);
        if (!this.save() && this.revertsFailedChanges()) {
            this.revertChange(path, previousElement, previousChange, wasDirty);
            value.setStoredValue(previousStoredValue);
            return;
        }
        T newValue = value.getValueOrNull();
        if (!Objects.equals(previousValue, newValue)) value.onValueChanged(previousValue, newValue);
    }

    /**
     * Creates the object for a newly defined value. Override this to use an own subclass of {@link ConfigValue}, for example to limit values or to react to changes.
     */
    @NotNull
    protected <T> ConfigValue<T> createValue(@NotNull ValuePath path, @NotNull Type type, @Nullable T defaultValue, boolean hasDefaultValue) {
        return new ConfigValue<>(this, path, type, defaultValue, hasDefaultValue);
    }

    @NotNull
    private synchronized <T> ConfigValue<T> define(@Nullable String section, @NotNull String key, @NotNull Type type, @Nullable T defaultValue, boolean hasDefaultValue) {
        return this.addValue(this.createValue(ValuePath.of(section, key), Objects.requireNonNull(type), defaultValue, hasDefaultValue));
    }

    /**
     * Registers a value object that the subclass created by itself, and loads its value from the file. Only needed for own methods that define values with more than {@link #createValue} gets, like
     * limits. To use an own class for {@link #option(String, Object)} and {@link #optional(String, Class)}, overriding {@code createValue} is enough.
     *
     * @return The same object.
     * @throws IllegalArgumentException If the value belongs to another config, if its key is already defined, or if its default can't get stored as JSON and read
     *         again.
     */
    @NotNull
    protected final synchronized <T, V extends ConfigValue<T>> V addValue(@NotNull V value) {
        ValuePath path = value.getPath();
        if (value.getConfig() != this) throw new IllegalArgumentException("Config value '" + path + "' belongs to another config.");
        if (this.registeredValues.containsKey(path)) throw new IllegalArgumentException("Config value '" + path + "' is already defined.");
        // Fails right away if the default can't be stored
        if (value.hasDefaultValue()) this.requireReadable(this.serialize(value.getDefaultValue(), value.getType(), path), value.getType(), path);
        this.registeredValues.put(path, value);
        this.loadValue(value);
        return value;
    }

    private <T> void reloadValue(@NotNull ConfigValue<T> value) {
        T previousValue = value.getValueOrNull();
        this.loadValue(value);
        T newValue = value.getValueOrNull();
        if (!Objects.equals(previousValue, newValue)) value.onValueChanged(previousValue, newValue);
    }

    /**
     * Sets a value to what the document has for it, or to its default if there is nothing usable.
     */
    private <T> void loadValue(@NotNull ConfigValue<T> value) {
        ValuePath path = value.getPath();
        if (this.loadValueFrom(value, path)) return;
        List<ValuePath> previousPaths = value.getPreviousPaths();
        for (ValuePath previousPath : previousPaths) {
            // Another value can use the old name by now
            if (this.registeredValues.containsKey(previousPath) || !this.loadValueFrom(value, previousPath)) continue;
            this.changeElement(previousPath, new PendingChange(null, false));
            return;
        }
        if (this.loadValueFromLegacySection(value, path) || previousPaths.stream().anyMatch(previousPath -> this.loadValueFromLegacySection(value, previousPath))) {
            // The old file is already gone, and only the first start knows the old sections, so the value would be lost if nobody saves it. Not save(), because this can run in the constructor.
            this.saveDocument();
            return;
        }

        value.setStoredValue(null);
        if (!value.hasDefaultValue()) return;
        T defaultValue = value.getDefaultValue();
        // If the document has a value here, it's a broken one that needs to be replaced
        this.changeElement(path, new PendingChange(this.serialize(defaultValue, value.getType(), path), isMissing(getElement(this.values, path))));
        value.setStoredValue(defaultValue);
    }

    /**
     * Konkrete found values by their key alone and left them in the category they had when they got saved the first time. So values that got moved to another category since then are still in the old one.
     * The old place doesn't get emptied, because it could belong to a value with the same key that gets defined later.
     */
    private <T> boolean loadValueFromLegacySection(@NotNull ConfigValue<T> value, @NotNull ValuePath path) {
        String legacySection = this.legacySections.get(path.key);
        if (legacySection == null) return false;
        ValuePath legacyPath = new ValuePath(legacySection, path.key);
        return !this.registeredValues.containsKey(legacyPath) && this.loadValueFrom(value, legacyPath);
    }

    /**
     * @return If the document has a usable value at the source, which can be an old place of the value.
     */
    private <T> boolean loadValueFrom(@NotNull ConfigValue<T> value, @NotNull ValuePath source) {
        JsonElement element = getElement(this.values, source);
        if (isMissing(element)) return false;
        T storedValue = this.deserialize(element, value.getType(), source);
        T limitedValue = storedValue != null ? this.limitLoadedValue(value, storedValue, source) : null;
        if (limitedValue == null) return false;
        // Never writes a value back that is fine, because Java can store numbers differently, and objects can have properties their class doesn't know
        if (!limitedValue.equals(storedValue)) {
            this.changeElement(value.getPath(), new PendingChange(this.serialize(limitedValue, value.getType(), value.getPath()), false));
        } else if (!source.equals(value.getPath())) {
            this.changeElement(value.getPath(), new PendingChange(element.deepCopy(), false));
        }
        value.setStoredValue(limitedValue);
        return true;
    }

    @Nullable
    private <T> T limitLoadedValue(@NotNull ConfigValue<T> value, @NotNull T storedValue, @NotNull ValuePath source) {
        try {
            T limitedValue = value.limitValue(storedValue);
            if (limitedValue == null) LOGGER.warn("[PERSEPHONE] Ignoring value '{}' in config {}, because it isn't allowed.", source, this.file);
            return limitedValue;
        } catch (RuntimeException ex) {
            LOGGER.warn("[PERSEPHONE] Ignoring value '{}' in config {}, because checking it failed.", source, this.file, ex);
            return null;
        }
    }

    private void loadInitialValues() {
        if (Files.exists(this.file)) {
            this.values = this.readDocument();
            return;
        }
        if (this.legacyFile == null || Files.notExists(this.legacyFile)) return;

        this.migrationPending = true;
        try {
            LegacyConfigReader.Result result = LegacyConfigReader.read(this.legacyFile);
            this.values = result.getValues();
            this.dirty = true;
            for (Map.Entry<String, JsonElement> section : this.values.entrySet()) {
                for (String key : section.getValue().getAsJsonObject().keySet()) {
                    this.legacySections.put(key, section.getKey());
                }
            }
            if (!result.isComplete()) {
                this.migrationPending = false;
                LOGGER.warn("[PERSEPHONE] Legacy config {} contains unrecognized data. Everything else gets converted, and the old file doesn't get removed.", this.legacyFile);
            }
        } catch (IOException | RuntimeException ex) {
            this.migrationBlocked = true;
            LOGGER.error("[PERSEPHONE] Failed to read legacy config {}. The replacement config will not be written until the legacy file can be read.", this.legacyFile, ex);
            return;
        }

        // This runs in the constructor, so it must not call save(). Overriding methods would run before the fields of their class are set.
        this.saveDocument();
    }

    @NotNull
    private JsonObject readDocument() {
        JsonObject document = this.readDocumentOrNull();
        return document != null ? document : new JsonObject();
    }

    @Nullable
    private JsonObject readDocumentOrNull() {
        try {
            JsonElement root = JsonParser.parseString(FileUtils.readText(this.file));
            if (root.isJsonObject()) return root.getAsJsonObject();
            LOGGER.warn("[PERSEPHONE] Ignoring config {} because its JSON root is not an object.", this.file);
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to read config {}. It will be repaired when a value is next saved.", this.file, ex);
        }
        return null;
    }

    /**
     * Doesn't wait for the drive, because values get saved on every change, for example for every step while dragging a slider in the render thread.
     */
    private boolean writeDocument() {
        synchronized (FILE_WRITE_LOCK) {
            try {
                FileUtils.writeTextWithoutWaiting(this.file, this.gson.toJson(this.createDocumentToWrite()) + System.lineSeparator());
                return true;
            } catch (IOException | RuntimeException ex) {
                LOGGER.error("[PERSEPHONE] Failed to write config {}.", this.file, ex);
                return false;
            }
        }
    }

    /**
     * Applies this instance's pending changes to the current file content instead of writing the in-memory document as a whole.
     * Other values in the file may have been edited by hand or written by another instance since this instance loaded the file.
     * The in-memory document is only written as a whole when the file is missing or damaged, which also repairs it.
     *
     * @throws IOException If the damaged file can't get a backup. It must not be replaced then, because a small typo in it would cost the user all settings.
     */
    @NotNull
    private JsonObject createDocumentToWrite() throws IOException {
        if (!Files.exists(this.file)) return this.values.deepCopy();
        JsonObject document = this.readDocumentOrNull();
        if (document == null) {
            if (Files.size(this.file) > 0L) LOGGER.warn("[PERSEPHONE] Replacing damaged config {}. Its old content is in {}.", this.file, FileBackups.createBackup(this.file));
            return this.values.deepCopy();
        }
        for (Map.Entry<ValuePath, PendingChange> entry : this.pendingChanges.entrySet()) {
            ValuePath path = entry.getKey();
            PendingChange change = entry.getValue();
            if (change.value == null) {
                removeElement(document, path);
            } else if (!change.onlyIfMissing || isMissing(getElement(document, path))) {
                putElement(document, path, change.value.deepCopy());
            }
        }
        return document;
    }

    private void finishMigration() {
        if (!this.migrationPending || this.legacyFile == null) return;
        try {
            Files.deleteIfExists(this.legacyFile);
            this.migrationPending = false;
            LOGGER.info("[PERSEPHONE] Converted legacy config {} to {}.", this.legacyFile, this.file);
        } catch (IOException ex) {
            LOGGER.warn("[PERSEPHONE] Converted legacy config {} but could not remove the old file.", this.legacyFile, ex);
        }
    }

    @Nullable
    private <T> T deserialize(@NotNull JsonElement element, @NotNull Type type, @NotNull ValuePath path) {
        try {
            return this.deserialize(element, type);
        } catch (RuntimeException ex) {
            LOGGER.warn("[PERSEPHONE] Ignoring invalid value '{}' in config {}.", path, this.file, ex);
            return null;
        }
    }

    @Nullable
    private <T> T deserialize(@NotNull JsonElement element, @NotNull Type type) {
        if (!this.isCompatibleJsonType(element, type)) throw new JsonParseException("Unexpected JSON value type");
        T value = this.gson.fromJson(element, type);
        if (value instanceof Float && !Float.isFinite((Float) value)) throw new JsonParseException("Non-finite float");
        if (value instanceof Double && !Double.isFinite((Double) value)) throw new JsonParseException("Non-finite double");
        return value;
    }

    /**
     * Gson can write some objects that it can't read again, for example of interfaces and of lists without an empty constructor. Without this check, nobody would notice that before a restart, when the
     * saved value is already lost. A default that gets read as {@code null} is fine, because the value falls back to the default then.
     */
    private void requireReadable(@NotNull JsonElement serializedValue, @NotNull Type type, @NotNull ValuePath path) {
        try {
            this.deserialize(serializedValue, type);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Config value '" + path + "' can get stored as JSON, but not read again. Its type may need a type adapter, or isCompatibleJsonType() has to know what the adapter writes: " + type.getTypeName(), ex);
        }
    }

    @NotNull
    private JsonElement serialize(@NotNull Object value, @NotNull Type type, @NotNull ValuePath path) {
        try {
            JsonElement serializedValue = this.gson.toJsonTree(value, type);
            if (serializedValue == null || serializedValue.isJsonNull()) throw new IllegalArgumentException("Serialized value is null");
            return serializedValue;
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Failed to serialize config value '" + path + "'.", ex);
        }
    }

    /**
     * Changes a value in memory and marks it for the next save.
     */
    private void changeElement(@NotNull ValuePath path, @NotNull PendingChange change) {
        putOrRemoveElement(this.values, path, change.value);
        this.pendingChanges.put(path, change);
        this.dirty = true;
    }

    private void revertChange(@NotNull ValuePath path, @Nullable JsonElement previousElement, @Nullable PendingChange previousChange, boolean wasDirty) {
        putOrRemoveElement(this.values, path, previousElement);
        if (previousChange != null) {
            this.pendingChanges.put(path, previousChange);
        } else {
            this.pendingChanges.remove(path);
        }
        this.dirty = wasDirty;
    }

    private static void putOrRemoveElement(@NotNull JsonObject document, @NotNull ValuePath path, @Nullable JsonElement value) {
        if (value != null) {
            putElement(document, path, value);
        } else {
            removeElement(document, path);
        }
    }

    private static boolean isMissing(@Nullable JsonElement element) {
        return element == null || element.isJsonNull();
    }

    private static boolean isSimpleValue(@NotNull Object value) {
        return value instanceof Boolean || value instanceof String || value instanceof Enum<?> || value instanceof Integer || value instanceof Float || value instanceof Double || value instanceof Long || value instanceof Character || value instanceof Short || value instanceof Byte;
    }

    @Nullable
    private static JsonElement getElement(@NotNull JsonObject document, @NotNull ValuePath path) {
        if (path.section == null) return document.get(path.key);
        JsonElement section = document.get(path.section);
        return section != null && section.isJsonObject() ? section.getAsJsonObject().get(path.key) : null;
    }

    private static void putElement(@NotNull JsonObject document, @NotNull ValuePath path, @NotNull JsonElement value) {
        if (path.section == null) {
            document.add(path.key, value);
            return;
        }
        JsonElement existingSection = document.get(path.section);
        JsonObject section = existingSection != null && existingSection.isJsonObject() ? existingSection.getAsJsonObject() : new JsonObject();
        section.add(path.key, value);
        document.add(path.section, section);
    }

    private static void removeElement(@NotNull JsonObject document, @NotNull ValuePath path) {
        if (path.section == null) {
            document.remove(path.key);
            return;
        }
        JsonElement existingSection = document.get(path.section);
        if (existingSection == null || !existingSection.isJsonObject()) return;
        JsonObject section = existingSection.getAsJsonObject();
        section.remove(path.key);
        if (section.size() == 0) document.remove(path.section);
    }

    /**
     * Checks if stored JSON fits to the type of a value before it gets deserialized. Everything that doesn't fit gets ignored, so the value goes back to its default. The default itself has to fit too,
     * otherwise the value can't get defined.
     * Without this check, Gson would silently convert wrong types, for example the string {@code "5"} to a number.
     */
    protected boolean isCompatibleJsonType(@NotNull JsonElement element, @NotNull Type type) {
        if (!(type instanceof Class<?>)) return true;
        Class<?> valueClass = (Class<?>) type;
        if (valueClass == String.class || valueClass == Character.class || valueClass == char.class || valueClass.isEnum()) return element.isJsonPrimitive() && element.getAsJsonPrimitive().isString();
        if (valueClass == Boolean.class || valueClass == boolean.class) return element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean();
        if (Number.class.isAssignableFrom(valueClass) || valueClass.isPrimitive()) return element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber();
        if (JsonObject.class.isAssignableFrom(valueClass)) return element.isJsonObject();
        return true;
    }

    /**
     * Gets the type of a value that only has a default to tell it. That's its class, or the class of the whole enum if it's an enum value.
     *
     * @throws IllegalArgumentException If the class of the default has type parameters, like all lists and maps. Java doesn't know at runtime what is in a {@code List<Integer>}, so Gson would read
     *         its numbers as doubles. And the classes behind {@code List.of()} and similar methods can only get written, but not read again. Both would only show up after a restart, when the saved
     *         value is already lost.
     */
    @NotNull
    protected static Type getTypeOfDefault(@NotNull ValuePath path, @NotNull Object defaultValue) {
        // Enum values with own methods have a class of their own, and Gson couldn't read the other values with it
        Class<?> type = (defaultValue instanceof Enum<?> enumValue) ? enumValue.getDeclaringClass() : defaultValue.getClass();
        Class<?> elementType = type;
        while (elementType.isArray()) elementType = elementType.getComponentType();
        if (elementType.getTypeParameters().length == 0) return type;
        throw new IllegalArgumentException("The default of config value '" + path + "' has the class " + elementType.getName() + ", which doesn't tell the type of its content. Use the method with a type instead, for example with 'new TypeToken<List<String>>() {}.getType()', or with the class itself if it has its own type adapter.");
    }

    @NotNull
    private static Path normalize(@NotNull Path path) {
        return Objects.requireNonNull(path).toAbsolutePath().normalize();
    }

    @NotNull
    private static String requireName(@NotNull String name, @NotNull String kind) {
        String validatedName = Objects.requireNonNull(name).trim();
        if (validatedName.isEmpty()) throw new IllegalArgumentException("Config " + kind + " must not be empty.");
        return validatedName;
    }

    /**
     * @param value The new value, or {@code null} if it got removed.
     * @param onlyIfMissing True for defaults of values that weren't in the file when it got loaded. If the file has a value by now, or couldn't be read back then, the default must not replace it.
     */
    private record PendingChange(@Nullable JsonElement value, boolean onlyIfMissing) {
    }

    /**
     * The place of a value in the file: its section, if it has one, and its key.
     */
    public static final class ValuePath {

        @Nullable
        private final String section;
        private final String key;

        private ValuePath(@Nullable String section, @NotNull String key) {
            this.section = section;
            this.key = key;
        }

        /**
         * @param section The name of the section, or {@code null} for values outside of all sections.
         * @throws IllegalArgumentException If the section or the key is blank.
         */
        @NotNull
        public static ValuePath of(@Nullable String section, @NotNull String key) {
            return new ValuePath(section != null ? requireName(section, "section") : null, requireName(key, "key"));
        }

        /**
         * @return The name of the section, or {@code null} for values outside of all sections.
         */
        @Nullable
        public String getSection() {
            return this.section;
        }

        @NotNull
        public String getKey() {
            return this.key;
        }

        @Override
        public boolean equals(Object object) {
            if (this == object) return true;
            if (!(object instanceof ValuePath)) return false;
            ValuePath valuePath = (ValuePath) object;
            return Objects.equals(this.section, valuePath.section) && this.key.equals(valuePath.key);
        }

        @Override
        public int hashCode() {
            return Objects.hash(this.section, this.key);
        }

        @Override
        public String toString() {
            return this.section != null ? this.section + "." + this.key : this.key;
        }

    }

}
