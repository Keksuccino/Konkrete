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
import java.util.function.Function;

/**
 * Something that {@link PlaceholderParser} replaces in texts, for example <code>{"placeholder":"mymod_coins","params":{"player":"Steve"}}</code>.
 *
 * <p>Simple placeholders only need a {@link SimplePlaceholder}, and {@link LocalizedPlaceholder} is the best base for classes. Register them once while the game starts:</p>
 * <pre>{@code
 * PlaceholderRegistry.register("mymod", SimplePlaceholder.builder("mymod_coins", PlaceholderAvailability.WORLD, dps -> String.valueOf(getCoins(dps.getString("player", "Steve"))))
 *         .parameter("player", "Steve")
 *         .build());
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
     * Returns the text that replaces the placeholder. The parser calls this up to every frame for every different placeholder of a text, and in every thread that parses texts, unless
     * {@link #canRunAsync()} returns false.
     *
     * <ul>
     *     <li><b>Never wait for files, the web or a server in here</b>, or the game freezes until they answer. Load them in the background, for example with a
     *     {@link de.keksuccino.persephone.placeholder.placeholders.PlaceholderFileCache} or a {@link de.keksuccino.persephone.web.WebCache}, and return an empty text until the value is there.</li>
     *     <li>If there is no value right now, return an empty text, or {@code 0} if the result normally is a number, so calculations with it still work.</li>
     *     <li>NULL is for placeholders that the user has to fix, for example because a parameter is invalid. The placeholder then stays in the text, where the user can see it. An exception does the
     *     same and gets logged.</li>
     *     <li><b>Escape texts that other people wrote</b>, like chat messages, names or content from the web, with
     *     {@link de.keksuccino.persephone.text.TextEscaper#escape(String, String) TextEscaper.escape(text, "\"$")}. The parser also replaces the placeholders and variables in the result, so strangers
     *     could run placeholders on the computer of the user otherwise. The backslashes stay visible in the text.</li>
     * </ul>
     *
     * @param dps The placeholder with its parameters, whose values already have their own placeholders replaced.
     * @return The text that replaces the placeholder, which can contain placeholders again. NULL keeps the placeholder as it stands in the text.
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
     * The placeholder with the default values of all its parameters, except for the hidden ones. Parameters without a default value are empty. It's always the same, so use it for examples and
     * documentation. If someone picks the placeholder from a list, use {@link #getInitialPlaceholderString()} instead.
     *
     * <p>{@link DeserializedPlaceholderString#toString()} returns the text of the placeholder.</p>
     *
     * @see Parameter#getDefaultValue()
     */
    @NotNull
    public DeserializedPlaceholderString getDefaultPlaceholderString() {
        return this.createPlaceholderString(Parameter::getDefaultValue);
    }

    /**
     * What should get added to a text when someone picks this placeholder from a list. Like {@link #getDefaultPlaceholderString()}, but its values fit to what exists right now, for example the first server of the server list. Only for the main thread.
     *
     * <p>{@link DeserializedPlaceholderString#toString()} returns the text of the placeholder.</p>
     *
     * @see Parameter#getInitialValue()
     */
    @NotNull
    public DeserializedPlaceholderString getInitialPlaceholderString() {
        return this.createPlaceholderString(Parameter::getInitialValue);
    }

    @NotNull
    private DeserializedPlaceholderString createPlaceholderString(@NotNull Function<Parameter, String> valueGetter) {
        Map<String, String> params = new LinkedHashMap<>();
        for (Parameter parameter : PlaceholderRegistry.getParameters(this)) {
            if (!parameter.isHidden()) params.put(parameter.getName(), valueGetter.apply(parameter));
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
     * If the placeholder works in every thread, which is true by default. <b>Return false if it reads anything from the world, the player, entities or screens</b>, because that is only safe in the
     * main thread. All other threads then keep the placeholder as it stands in the text.
     *
     * <p>The main thread is the render thread of the client, or the server thread of a dedicated server. The server thread of a singleplayer world is not the main thread.</p>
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
     * If the placeholder can get replaced in the current thread and on this side, see {@link #canRunAsync()} and {@link #isClientOnly()}. The parser calls this for every placeholder of every text, so
     * only code that calls {@link #getReplacementFor} itself has to do it too.
     *
     * <p>Don't call this only to find out if the placeholder works. The first time it returns false, that gets logged and reported to the listeners of {@link PlaceholderParser#addSkipListener}, which
     * can show an error to the user. {@link #isAvailable()} has no side effects, but doesn't check the thread.</p>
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
