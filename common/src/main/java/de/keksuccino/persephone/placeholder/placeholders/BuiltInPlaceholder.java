package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.LocalizedPlaceholder;
import de.keksuccino.persephone.placeholder.LogCooldownTracker;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.SimplePlaceholder;
import de.keksuccino.persephone.registry.Category;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.Function;

/**
 * The base of Persephone's own placeholders. Their localization key always is {@code persephone.placeholders.} and the identifier. Other mods should use {@link LocalizedPlaceholder}.
 */
@ApiStatus.Internal
public abstract class BuiltInPlaceholder extends LocalizedPlaceholder {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final long LOG_COOLDOWN_MILLIS = 10_000L;
    private static final LogCooldownTracker LOG_COOLDOWN = new LogCooldownTracker(LOG_COOLDOWN_MILLIS, 256, 1_048_576L);

    private List<String> legacyIdentifiers = List.of();

    protected BuiltInPlaceholder(@NotNull String id, @NotNull Category category, @NotNull PlaceholderAvailability availability, @NotNull Parameter... parameters) {
        super(id, getLocalizationKey(id), category, List.of(availability), parameters);
    }

    /**
     * For placeholders that don't need an own class.
     */
    @NotNull
    static SimplePlaceholder.Builder builder(@NotNull String id, @NotNull Category category, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        return SimplePlaceholder.builder(id, PlaceholderAvailability.EVERYWHERE, replacement).category(category).localizationKey(getLocalizationKey(id));
    }

    @NotNull
    private static String getLocalizationKey(@NotNull String id) {
        return "persephone.placeholders." + id;
    }

    /**
     * Only works before the placeholder gets registered.
     *
     * @see #getLegacyIdentifiers()
     */
    @NotNull
    public final BuiltInPlaceholder withLegacyIdentifiers(@NotNull String... identifiers) {
        this.legacyIdentifiers = List.of(identifiers);
        return this;
    }

    @Override
    @NotNull
    public final List<String> getLegacyIdentifiers() {
        return this.legacyIdentifiers;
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
