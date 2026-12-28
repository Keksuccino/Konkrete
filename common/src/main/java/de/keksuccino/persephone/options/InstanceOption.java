package de.keksuccino.persephone.options;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.OptionInstance;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Nearly all options are like this.
 */
final class InstanceOption<T> extends MinecraftOption {

    private static final Gson GSON = new Gson();

    private final OptionInstance<T> instance;
    /** The last requested value, because options rarely change, but can get read in every frame. */
    @Nullable
    private SavedValue<T> savedValue;

    InstanceOption(@NotNull String name, @NotNull OptionInstance<T> instance) {
        super(name);
        this.instance = instance;
    }

    @Override
    public @NotNull String get() {
        return this.getSavedValue().json();
    }

    @Override
    public @NotNull String getText() {
        return this.getSavedValue().text();
    }

    @NotNull
    private SavedValue<T> getSavedValue() {
        T value = this.instance.get();
        SavedValue<T> saved = this.savedValue;
        if ((saved == null) || !saved.value().equals(value)) {
            JsonElement json = this.instance.codec().encodeStart(JsonOps.INSTANCE, value).result().orElse(null);
            String jsonText = (json != null) ? GSON.toJson(json) : "";
            saved = new SavedValue<>(value, jsonText, ((json != null) && json.isJsonPrimitive()) ? json.getAsString() : jsonText);
            this.savedValue = saved;
        }
        return saved;
    }

    @Override
    public boolean set(@NotNull String value) {
        T parsedValue = this.parse(value);
        // Minecraft resets the option to its default value if the new one isn't allowed
        if ((parsedValue == null) || this.instance.values().validateValue(parsedValue).isEmpty()) return false;
        this.instance.set(parsedValue);
        return true;
    }

    @Nullable
    private T parse(@NotNull String value) {
        try {
            T parsedValue = this.decode(JsonParser.parseString(value));
            if (parsedValue != null) return parsedValue;
        } catch (JsonParseException ignored) {
        }
        // Texts can also be without quotes, which often is no valid JSON
        return this.decode(new JsonPrimitive(value));
    }

    @Nullable
    private T decode(@NotNull JsonElement json) {
        return this.instance.codec().parse(JsonOps.INSTANCE, json).result().orElse(null);
    }

    @Override
    public @NotNull OptionInstance<?> getOptionInstance() {
        return this.instance;
    }

    private record SavedValue<T>(@NotNull T value, @NotNull String json, @NotNull String text) {
    }

}
