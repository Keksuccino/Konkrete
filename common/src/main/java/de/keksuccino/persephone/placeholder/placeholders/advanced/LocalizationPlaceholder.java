package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.locale.Language;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Translates a localization key to the language of the game. Unknown keys stay as they are.
 */
public final class LocalizationPlaceholder extends BuiltInPlaceholder {

    private static final Parameter KEY = Parameter.builder("key", ParameterType.LOOKUP).lookup(ParameterLookups.LOCALIZATION_KEYS).defaultValue("menu.singleplayer").build();
    private static final List<Function<String, String>> FALLBACKS = new CopyOnWriteArrayList<>();

    public LocalizationPlaceholder() {
        super("local", Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, KEY);
    }

    /**
     * Adds translations for keys that no language file of the game has, for example ones that a mod loads from its config directory.
     *
     * @param fallback Gets a key and returns its translation, or NULL if it doesn't have one. Has to be fast and thread-safe.
     */
    public static void addFallback(@NotNull Function<String, String> fallback) {
        FALLBACKS.add(Objects.requireNonNull(fallback));
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String key = dps.getValue(KEY);
        if (key == null) return null;
        String translation = translate(key);
        if (!translation.equals(key)) return translation;
        for (Function<String, String> fallback : FALLBACKS) {
            String fallbackTranslation = fallback.apply(key);
            if ((fallbackTranslation != null) && !fallbackTranslation.equals(key)) return fallbackTranslation;
        }
        return key;
    }

    /**
     * Does the same as {@code I18n}, which only exists on the client, so translations look like everywhere else in the game. For example, {@code %%} becomes {@code %}.
     */
    @NotNull
    private static String translate(@NotNull String key) {
        String translation = Language.getInstance().getOrDefault(key);
        if (translation.indexOf('%') < 0) return translation;
        try {
            return String.format(Locale.ROOT, translation);
        } catch (IllegalFormatException ex) {
            return "Format error: " + translation;
        }
    }

}
