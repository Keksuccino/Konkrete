package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.registry.Describable;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Something that {@link PlaceholderParser} replaces in texts, for example <code>{"placeholder":"mymod_coins","params":{"player":"Steve"}}</code>.
 *
 * <p>Simple placeholders only need a {@link SimplePlaceholder}, and {@link LocalizedPlaceholder} is the best base for classes. Register them once while the game starts:</p>
 * <pre>{@code
 * PlaceholderRegistry.register("mymod", SimplePlaceholder.builder("mymod_coins", PlaceholderAvailability.WORLD, dps -> String.valueOf(getCoins(dps.getString("player", "")))).parameter("player", "Steve").build());
 * }</pre>
 *
 * <p>Placeholders get replaced every frame and in many threads, so everything here has to be fast and thread-safe, or limited to the main thread with {@link #canRunAsync()}.</p>
 *
 * <p>People use the identifiers, parameter names and results of placeholders in their texts. Identifiers and names can only change if the old ones become {@linkplain #getLegacyIdentifiers() legacy identifiers} and {@linkplain Parameter#getLegacyNames() legacy names}.</p>
 */
public abstract class Placeholder implements Describable {

    private static final Logger LOGGER = LogManager.getLogger();

    protected final String id;
    private volatile boolean skipReported = false;

    /**
     * @param id See {@link #getIdentifier()}.
     */
    public Placeholder(@NotNull String id) {
        this.id = Objects.requireNonNull(id);
    }

    /**
     * @param dps The placeholder with its parameters, whose values already have their own placeholders replaced.
     * @return The text that replaces the placeholder, which can contain placeholders again. NULL keeps the placeholder as it stands in the text, for example because its parameters are invalid.
     */
    @Nullable
    public abstract String getReplacementFor(@NotNull DeserializedPlaceholderString dps);

    /**
     * Where the placeholder works. Outside of these places, it can be empty or return something useless. This only informs the user, so the placeholder still gets replaced everywhere, except for {@linkplain PlaceholderParser#preview previews}.
     *
     * @return At least one place, and always the same ones.
     */
    @NotNull
    public abstract List<PlaceholderAvailability> getAvailability();

    /**
     * If the placeholder works where the game is right now. Always false on dedicated servers if it is {@linkplain #isClientOnly() only for the client}. Only for the main thread.
     */
    public final boolean isAvailable() {
        return !this.isOnWrongSide() && PlaceholderAvailability.isAnyCurrent(this.getAvailability());
    }

    @Override
    @NotNull
    public String getIdentifier() {
        return this.id;
    }

    /**
     * The placeholder with the default values of all its parameters, except for the hidden ones.
     *
     * @see Parameter#getDefaultValue()
     */
    @NotNull
    public DeserializedPlaceholderString getDefaultPlaceholderString() {
        return this.getDefaultPlaceholderString(false, null);
    }

    /**
     * What editors should add to the text when someone picks this placeholder. Its values fit to what exists right now, for example the first server of the server list. Only for the main thread.
     *
     * @param editor Where the placeholder gets added to, see {@link #isShownIn(Object)}.
     * @see Parameter#getDefaultValue(Object)
     */
    @NotNull
    public DeserializedPlaceholderString getDefaultPlaceholderString(@Nullable Object editor) {
        return this.getDefaultPlaceholderString(true, editor);
    }

    @NotNull
    private DeserializedPlaceholderString getDefaultPlaceholderString(boolean useLookups, @Nullable Object editor) {
        Map<String, String> params = new LinkedHashMap<>();
        for (Parameter parameter : PlaceholderRegistry.getParameters(this)) {
            if (!parameter.isHidden()) params.put(parameter.getName(), useLookups ? parameter.getDefaultValue(editor) : parameter.getDefaultValue());
        }
        return DeserializedPlaceholderString.build(this.getIdentifier(), params);
    }

    /**
     * Identical placeholders in one text get replaced only once and share their replacement, which saves a lot of work in long texts.
     * Return true here if this placeholder returns a new value on every call, like a random number, so every occurrence of it
     * gets its own {@link #getReplacementFor(DeserializedPlaceholderString)} call and its own value.
     * Placeholders that have such a placeholder in their parameters then get replaced at every occurrence too, and the values of these parameters don't get cached.
     *
     * <p>This only affects one parse of a text. Whole parsed texts still get cached for the caching duration (see {@link PlaceholderParser#setCachingDuration}),
     * so a text keeps the values of its placeholders for that time.</p>
     *
     * <p>Gets called right before {@link #getReplacementFor(DeserializedPlaceholderString)}, with the same instance. Keep it cheap and
     * don't change the given instance.</p>
     *
     * @param dps The placeholder with its parameters, whose values already have their own placeholders replaced.
     */
    public boolean isEvaluatedPerOccurrence(@NotNull DeserializedPlaceholderString dps) {
        return false;
    }

    /**
     * Return false if the placeholder only works in the main thread, which is the render thread of the client, or the server thread of a dedicated server.
     * All other threads then keep it as it stands in the text.
     */
    public boolean canRunAsync() {
        return true;
    }

    /**
     * Return true if the placeholder only works on the client. Dedicated servers then keep it as it stands in the text.<br>
     * Classes of the client crash dedicated servers as soon as they get loaded, so it's better to never register such a placeholder there.
     */
    public boolean isClientOnly() {
        return false;
    }

    /**
     * If the placeholder can get replaced right now, see {@link #canRunAsync()} and {@link #isClientOnly()}. The first time it can't, that gets logged and reported to the
     * listeners of {@link PlaceholderParser#addSkipListener}. The parser calls this for every placeholder of every text.
     */
    public boolean checkAsync() {
        boolean wrongSide = this.isOnWrongSide();
        if (!wrongSide && (this.canRunAsync() || MainThread.isCurrent())) return true;
        if (!this.skipReported) this.reportSkip(wrongSide);
        return false;
    }

    private boolean isOnWrongSide() {
        return this.isClientOnly() && !MainThread.isClient();
    }

    private void reportSkip(boolean wrongSide) {
        synchronized (this) {
            if (this.skipReported) return;
            this.skipReported = true;
        }
        LOGGER.warn("[PERSEPHONE] The placeholder '{}' only works {}, so it didn't get replaced!", this.getIdentifier(), wrongSide ? "on the client" : "in the main thread");
        PlaceholderParser.notifySkipListeners(this);
    }

}
