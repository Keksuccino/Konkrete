package de.keksuccino.persephone.placeholder;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Something that {@link PlaceholderParser} replaces in texts, for example <code>{"placeholder":"mymod_coins","values":{"player":"Steve"}}</code>.
 *
 * <p>Simple placeholders only need a {@link SimplePlaceholder}, and {@link LocalizedPlaceholder} is the best base for classes. Register them once while the game starts:</p>
 * <pre>{@code
 * PlaceholderRegistry.register(SimplePlaceholder.builder("mymod_coins", dps -> String.valueOf(getCoins(dps.getString("player", "")))).value("player", "Steve").build());
 * }</pre>
 *
 * <p>Placeholders get replaced every frame and in many threads, so everything here has to be fast and thread-safe, or limited to the main thread with {@link #canRunAsync()}.</p>
 */
public abstract class Placeholder {

    private static final Logger LOGGER = LogManager.getLogger();

    protected final String id;
    private volatile boolean skipReported = false;

    /**
     * @param id Has to be unique across all mods, so it should start with the ID of the mod. It can't contain quotes.
     */
    public Placeholder(@NotNull String id) {
        this.id = Objects.requireNonNull(id);
    }

    /**
     * @param dps The placeholder with its values, which already have their own placeholders replaced.
     * @return The text that replaces the placeholder, which can contain placeholders again. NULL keeps the placeholder as it stands in the text, for example because its values are invalid.
     */
    @Nullable
    public abstract String getReplacementFor(@NotNull DeserializedPlaceholderString dps);

    /**
     * The names of all values the placeholder supports. Values with other names get ignored. Gets called once while registering the placeholder.
     *
     * @return NULL or an empty list if the placeholder has no values.
     */
    @Nullable
    public abstract List<String> getValueNames();

    /**
     * The localized name for lists of placeholders.
     */
    @NotNull
    public abstract String getDisplayName();

    /**
     * The lines of the localized description, or NULL if there is none.
     */
    @Nullable
    public abstract List<String> getDescription();

    /**
     * The localized category for lists of placeholders, which can be the name of a {@link PlaceholderCategory} or an own one.
     *
     * @return NULL counts as {@link PlaceholderCategory#OTHER}.
     */
    @Nullable
    public abstract String getCategory();

    /**
     * The example that editors add to the text when someone picks this placeholder. By default, all of its values are empty.
     */
    @NotNull
    public DeserializedPlaceholderString getDefaultPlaceholderString() {
        Map<String, String> values = new LinkedHashMap<>();
        for (String name : PlaceholderRegistry.getValueNames(this)) {
            values.put(name, "");
        }
        return DeserializedPlaceholderString.build(this.getIdentifier(), values);
    }

    @NotNull
    public String getIdentifier() {
        return this.id;
    }

    /**
     * Other identifiers that also work in texts, for example old ones. Main identifiers of other placeholders always win over them.
     */
    @Nullable
    public List<String> getAlternativeIdentifiers() {
        return null;
    }

    /**
     * If lists of placeholders should offer this placeholder. It always works in texts, no matter what this returns.
     *
     * @param editor Where the placeholder would get added to, for example a screen or editor. The mod that shows the list decides what this is. NULL if it is unknown.
     */
    public boolean shouldShowUpInPlaceholderMenu(@Nullable Object editor) {
        return true;
    }

    /**
     * Identical placeholders in one text get replaced only once and share their replacement, which saves a lot of work in long texts.
     * Return true here if this placeholder returns a new value on every call, like a random number, so every occurrence of it
     * gets its own {@link #getReplacementFor(DeserializedPlaceholderString)} call and its own value.
     * Placeholders that have such a placeholder in their values then get replaced at every occurrence too, and these values don't get cached.
     *
     * <p>This only affects one parse of a text. Whole parsed texts still get cached for the caching duration (see {@link PlaceholderParser#setCachingDuration}),
     * so a text keeps the values of its placeholders for that time.</p>
     *
     * <p>Gets called right before {@link #getReplacementFor(DeserializedPlaceholderString)}, with the same instance. Keep it cheap and
     * don't change the given instance.</p>
     *
     * @param dps The placeholder with its values, which already have their own placeholders replaced.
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
        boolean wrongSide = this.isClientOnly() && !MainThread.isClient();
        if (!wrongSide && (this.canRunAsync() || MainThread.isCurrent())) return true;
        if (!this.skipReported) this.reportSkip(wrongSide);
        return false;
    }

    private void reportSkip(boolean wrongSide) {
        synchronized (this) {
            if (this.skipReported) return;
            this.skipReported = true;
        }
        LOGGER.warn("[PERSEPHONE] The placeholder '{}' only works {}, so it didn't get replaced!", this.getIdentifier(), wrongSide ? "on the client" : "in the main thread");
        PlaceholderParser.notifySkipListeners(this);
    }

    /**
     * Gets called right after the placeholder got registered.
     */
    public void onRegistered() {
    }

}
