package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.LocalizedPlaceholder;
import de.keksuccino.persephone.placeholder.LogCooldownTracker;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.SimplePlaceholder;
import de.keksuccino.persephone.text.TextLines;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The base of Persephone's own placeholders. Their localization key always is {@code persephone.placeholders.} and the identifier. Other mods should use {@link LocalizedPlaceholder}.
 */
@ApiStatus.Internal
public abstract class BuiltInPlaceholder extends LocalizedPlaceholder {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final long LOG_COOLDOWN_MILLIS = 10_000L;
    private static final LogCooldownTracker LOG_COOLDOWN = new LogCooldownTracker(LOG_COOLDOWN_MILLIS, 256, 1_048_576L);

    private final Map<String, String> exampleValues = new LinkedHashMap<>();

    /**
     * @param namesAndExamples The name of every value, followed by its content in the example that editors add to texts. If that is NULL, the example doesn't have the value.
     */
    protected BuiltInPlaceholder(@NotNull String id, @NotNull PlaceholderCategory category, @Nullable String... namesAndExamples) {
        super(id, getLocalizationKey(id), category, getNames(namesAndExamples));
        for (int i = 0; i < namesAndExamples.length; i += 2) {
            if (namesAndExamples[i + 1] != null) this.exampleValues.put(namesAndExamples[i], namesAndExamples[i + 1]);
        }
    }

    /**
     * For placeholders that don't need an own class.
     */
    @NotNull
    static SimplePlaceholder.Builder builder(@NotNull String id, @NotNull PlaceholderCategory category, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        String nameKey = getLocalizationKey(id);
        String descriptionKey = nameKey + ".desc";
        return SimplePlaceholder.builder(id, replacement).category(category).displayName(() -> Component.translatable(nameKey).getString()).description(() -> getDescription(descriptionKey));
    }

    @Nullable
    private static List<String> getDescription(@NotNull String key) {
        return Language.getInstance().has(key) ? TextLines.splitLines(Component.translatable(key).getString()) : null;
    }

    @NotNull
    private static String getLocalizationKey(@NotNull String id) {
        return "persephone.placeholders." + id;
    }

    @NotNull
    private static String[] getNames(@Nullable String... namesAndExamples) {
        String[] names = new String[namesAndExamples.length / 2];
        Arrays.setAll(names, i -> namesAndExamples[i * 2]);
        return names;
    }

    @Override
    @NotNull
    public DeserializedPlaceholderString getDefaultPlaceholderString() {
        return DeserializedPlaceholderString.build(this.getIdentifier(), this.exampleValues);
    }

    /**
     * For values that can be a local file or a URL.
     */
    protected static boolean isWebSource(@NotNull String source) {
        return source.regionMatches(true, 0, "http://", 0, 7) || source.regionMatches(true, 0, "https://", 0, 8);
    }

    /**
     * Tells the user in the log why the placeholder doesn't work. The same problem only gets logged every few seconds, because placeholders get replaced in every frame.
     *
     * @return Always NULL, which keeps the placeholder as it stands in the text, see {@link Placeholder#getReplacementFor(DeserializedPlaceholderString)}.
     */
    @Nullable
    protected final String fail(@NotNull DeserializedPlaceholderString dps, @NotNull String problem) {
        this.logProblem(dps, problem, null);
        return null;
    }

    /**
     * @see #fail(DeserializedPlaceholderString, String)
     */
    protected final void logProblem(@NotNull DeserializedPlaceholderString dps, @NotNull String problem, @Nullable Exception ex) {
        if (LOG_COOLDOWN.tryAcquire(problem + dps.placeholderString, System.currentTimeMillis())) LOGGER.error("[PERSEPHONE] {}: {}", problem, dps.placeholderString, ex);
    }

}
