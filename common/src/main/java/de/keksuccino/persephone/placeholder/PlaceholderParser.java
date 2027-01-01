package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.registry.SkipListeners;
import de.keksuccino.persephone.text.FormattingCodes;
import de.keksuccino.persephone.text.Translations;
import net.minecraft.locale.Language;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.UnaryOperator;

/**
 * Replaces placeholders like <code>{"placeholder":"mymod_coins"}</code> and variables like {@code $$name} in texts.
 *
 * <pre>{@code
 * // Fast enough to call it every frame, also for many texts
 * String text = PlaceholderParser.replacePlaceholders("You have {\"placeholder\":\"mymod_coins\"} coins!");
 * }</pre>
 *
 * <p>The parameters of placeholders can contain placeholders, and placeholders can return other placeholders:</p>
 * <pre>{@code
 * {"placeholder":"some_id","params":{"first":"{"placeholder":"other_id"}","second":"some text"}}
 * }</pre>
 *
 * <p><b>Only parse texts of your mod, the user and the modpack, never ones that other people wrote</b>, like chat messages, names of players and items, server descriptions or content from the web.
 * All placeholders in them would run on the computer of the user, and some of them read files or the clipboard, or load links, so strangers could get private data. Insert such texts after parsing
 * your own text, and don't parse the result again:</p>
 * <pre>{@code
 * String text = PlaceholderParser.replacePlaceholders(format).replace("%message%", message);
 * }</pre>
 *
 * <p>If such a text has to be a part of the parsed one, escape it with {@link de.keksuccino.persephone.text.TextEscaper#escape(String, String) TextEscaper.escape(text, "\"$")}. That leaves visible
 * backslashes in it. It also isn't safe in the parameters of placeholders that remove backslashes, like {@code json}.</p>
 *
 * <p>There can be spaces, tabs and line breaks between the parts of a placeholder. Texts that have to fit in one line can use {@code %n%} as line break there. Inside of values, all of these stay the way they are.</p>
 *
 * <p>{@code "values"} works the same way as {@code "params"}, and {@linkplain Placeholder#getLegacyIdentifiers() legacy identifiers} the same way as normal ones, but new placeholders never get written like that.</p>
 *
 * <p>Works in every thread and on dedicated servers. Values always come from the side that parses the text, and placeholders never know for which player a text is. So a server can't fill the values
 * of a certain player into a text, and placeholders that only exist on the client, like {@code player_name}, stay in the text there.</p>
 *
 * <p>Placeholders get added with {@link PlaceholderRegistry}, and variables for all texts with {@link VariableReferences}. Variables that only exist for one text or one thing that runs are
 * {@link LocalVariables}. Code that reads something right after changing it uses {@link FreshValuesScope}.</p>
 *
 * <p>All mods share one parser, so its settings count for the texts of all mods:</p>
 * <ul>
 *     <li><b>Caching duration:</b> The shortest one wins, see {@link #setCachingDuration}.</li>
 *     <li><b>Processors:</b> All of them run for every text, see {@link #addParsingProcessor}.</li>
 *     <li><b>Variables:</b> The longest name wins, see {@link VariableReferences}. Only {@link LocalVariables} don't count for other texts.</li>
 * </ul>
 */
public final class PlaceholderParser {

    /**
     * The most characters a text can have to get its placeholders replaced by {@link #replacePlaceholders(String)} and
     * {@link #replacePlaceholdersPreservingFormattingCodes(String)}. They answer longer texts, and longer parameters of nested placeholders,
     * with an error text, unless the text gets parsed with {@link #replacePlaceholdersWithoutLengthLimit(String, boolean)}.
     */
    // The weight limits of the caches a parse goes through are sized so each of them holds at least eight texts of this length, together
    // with their results and the parameters of their nested placeholders: the caches of PlaceholderResultCache, PlaceholderTemplate and
    // PlaceholderEvaluator. A text heavier than the weight limit of a cache never gets cached, so it would get scanned or compiled again
    // every frame, and a cache that only holds a few long texts does the same if several of them get shown. Change these limits together.
    public static final int MAX_TEXT_LENGTH = 100_000;

    static final String TEXT_TOO_LONG_LOCALIZATION_KEY = "persephone.placeholders.error.text_too_long";
    private static final String EMPTY_STRING = "";

    private static final Logger LOGGER = LogManager.getLogger();
    private static final SkipListeners<Placeholder> SKIP_LISTENERS = new SkipListeners<>();

    /** The values of parameters skip this processor, see {@link PlaceholderEvaluator}. */
    static final long FORMATTING_CODE_PROCESSOR_ID;
    /** Only marks when variables get resolved. The parser does that itself, because processors don't know the {@link LocalVariables} of a parse. */
    static final long VARIABLE_PROCESSOR_ID;

    /** The result of {@link #getTextTooLongMessage()} and the language it got translated with. */
    @Nullable
    private static volatile LocalizedMessage textTooLongMessage;

    static {
        // Keep this order: formatting codes in the values of variables don't get converted, and processors of mods see the values of variables
        FORMATTING_CODE_PROCESSOR_ID = addParsingProcessor(ParsingProcessorTiming.AFTER_REPLACING_PLACEHOLDERS, FormattingCodes::fromAmpersands);
        VARIABLE_PROCESSOR_ID = addParsingProcessor(ParsingProcessorTiming.AFTER_REPLACING_PLACEHOLDERS, VariableReferences::resolve);
    }

    private PlaceholderParser() {
    }

    // ---------------------------------------- Parsing ----------------------------------------

    /**
     * Replaces all placeholders and variables in the text, and converts its {@code &} formatting codes to {@code §}.
     *
     * <p><b>Never pass texts that other people wrote</b>, like chat messages, because all placeholders in them would run on the computer of the user. {@link PlaceholderParser} shows how to insert
     * them.</p>
     *
     * <p>Texts without placeholders and without {@code $$} come back exactly as they are, so their {@code &} codes don't get converted. If these codes should always work, call
     * {@link FormattingCodes#fromAmpersands(String)} on the result. That also converts codes in the values of variables, which normally stay as they are.</p>
     *
     * <p>Results get cached for a short time (see {@link #setCachingDuration}), so parsing the same text every frame is cheap. Texts that are different every time are expensive.
     * Always pass the same {@link String} instance if possible, which makes finding it in the cache a lot faster.</p>
     *
     * <p>Placeholders keep the text they have if they are unknown, fail, return NULL or can't get replaced in the current thread. {@link #findProblems(String)} finds broken ones.</p>
     *
     * @return The text with everything replaced, an empty text for NULL, or a localized error text if the text is longer than {@link #MAX_TEXT_LENGTH}.
     */
    @NotNull
    public static String replacePlaceholders(@Nullable String text) {
        return replacePlaceholders(text, LocalVariables.EMPTY, false);
    }

    /**
     * Like {@link #replacePlaceholders(String)}, but {@code &} formatting codes stay as they are, for example for texts with their own formatting or for URLs.
     * {@link RawValuePlaceholderResolver} is a lot faster for values that get read every frame, because this one never uses cached results.
     */
    @NotNull
    public static String replacePlaceholdersPreservingFormattingCodes(@Nullable String text) {
        return replacePlaceholders(text, LocalVariables.EMPTY, true);
    }

    /**
     * Like {@link #replacePlaceholders(String)}, but the text can also use variables that only exist for it, for example the value of a slider in the script of that slider.
     *
     * <pre>{@code
     * String text = PlaceholderParser.replacePlaceholders("Volume: $$value%", LocalVariables.of("value", () -> getVolume()), false);
     * }</pre>
     *
     * <p>Placeholders that return a {@code $$name} get the value of the local variable too, no matter if the text itself has a {@code $$} in it.</p>
     *
     * <p>Texts with a {@code $$} in them, or with placeholders that return one, get parsed again every time, because a cached result would be wrong for other variables. All others are as fast as without
     * local variables.</p>
     *
     * @param variables Win over variables of mods with the same name. Values that other people wrote have to be escaped, see {@link LocalVariables}.
     * @param preserveFormattingCodes If {@code &} formatting codes should stay as they are, like {@link #replacePlaceholdersPreservingFormattingCodes(String)} does it.
     */
    @NotNull
    public static String replacePlaceholders(@Nullable String text, @NotNull LocalVariables variables, boolean preserveFormattingCodes) {
        if (text == null) return EMPTY_STRING;
        if (isTooLongToParse(text)) return getTextTooLongMessage();
        return PlaceholderEvaluator.replacePlaceholders(text, null, false, PlaceholderEvaluator.createParsingContext(variables, preserveFormattingCodes, true), null);
    }

    /**
     * Replaces all placeholders in a text of any length.
     *
     * <p>{@link #replacePlaceholders(String)} and {@link #replacePlaceholdersPreservingFormattingCodes(String)} answer every text that is longer
     * than {@link #MAX_TEXT_LENGTH} with an error text, because replacing placeholders takes longer the longer a text is.
     * This method is for callers that limit the length of their text themselves and tell the user about their limit in their own way.</p>
     *
     * @param preserveFormattingCodes If {@code &} formatting codes should stay as they are, like {@link #replacePlaceholdersPreservingFormattingCodes(String)} does it.
     */
    @NotNull
    public static String replacePlaceholdersWithoutLengthLimit(@Nullable String text, boolean preserveFormattingCodes) {
        if (text == null) return EMPTY_STRING;
        return PlaceholderEvaluator.replacePlaceholders(text, null, false, PlaceholderEvaluator.createParsingContext(LocalVariables.EMPTY, preserveFormattingCodes, false), null);
    }

    /**
     * Shows what the text would look like right now, for example in an editor. Unlike {@link #replacePlaceholders(String)}, this never replaces placeholders that don't work where the game is right
     * now, see {@link Placeholder#getAvailability()}. They stay in the text, and the result has a list of them, so users can see why something is missing.
     *
     * <p>All other placeholders really run, also the ones that load links or files. So wait until the user stops typing before you preview the new text, or the game tries to load every unfinished
     * link.</p>
     *
     * <p>Some placeholders parse a text on their own while they get replaced, by calling {@link #replacePlaceholders(String)}. That is a normal parse, so it also replaces placeholders that don't work
     * right now.</p>
     *
     * <p>Doesn't use cached results, so it's not as fast as the normal methods. Good enough for a few texts per frame, but not for whole lists. Only for the main thread.</p>
     */
    @NotNull
    public static PlaceholderPreview preview(@Nullable String text) {
        return PlaceholderEvaluator.preview((text != null) ? text : EMPTY_STRING);
    }

    /**
     * Checks if the text contains placeholders or variables. This only looks for the start of a placeholder (<code>&#123;"placeholder":"</code>, with the same whitespace
     * between its tokens that placeholders allow) or {@code $$} followed by at least one character, which is very fast.
     * It does not check if the placeholder has an end, or if a placeholder or variable with that name exists.
     */
    public static boolean containsPlaceholders(@Nullable String text) {
        return PlaceholderEvaluator.containsPlaceholders(text);
    }

    /**
     * Finds the placeholders of the text, but not the ones in their parameters. {@link ParsedPlaceholder#getParameters()} returns the values, which can get searched again.
     *
     * @return A new list with the placeholders in the order they have in the text. Also contains unknown ones, but none without an end.
     */
    @NotNull
    public static List<ParsedPlaceholder> findPlaceholders(@Nullable String text) {
        List<ParsedPlaceholder> placeholders = new ArrayList<>();
        if (text == null) return placeholders;
        PlaceholderScanner scanner = new PlaceholderScanner(text);
        while (scanner.next()) {
            int start = scanner.start();
            placeholders.add(new ParsedPlaceholder(text.substring(start, scanner.end()), start, scanner.end(), scanner.identifierStart() - start));
        }
        return placeholders;
    }

    /**
     * Checks the text for everything that stops its placeholders from getting replaced, for example to underline it in an editor. Also checks placeholders in parameters.
     * Too slow for calling it every frame.
     *
     * @return A new list with the problems in the order they have in the text, empty if everything is fine.
     */
    @NotNull
    public static List<PlaceholderProblem> findProblems(@Nullable String text) {
        return (text != null) ? PlaceholderChecker.findProblems(text) : new ArrayList<>();
    }

    // ---------------------------------------- Caching ----------------------------------------

    /**
     * Sets for how long results get used again, which is 30 milliseconds by default. Shorter durations make placeholders update more often, longer ones make parsing cheaper.
     *
     * <p>If several mods set a duration, the shortest one counts for all of them, so no mod ever gets older results than it asked for. That's why mods should only set it if they really
     * need to, for example because the user picked a duration in their options.</p>
     *
     * @param modId Calling this again with the same mod ID replaces its duration.
     * @param durationMillis Gets asked for every parsed text, so it can return the current value of an option, but has to be fast and thread-safe. 0 turns caching off.
     */
    public static void setCachingDuration(@NotNull String modId, @NotNull LongSupplier durationMillis) {
        PlaceholderResultCache.setCachingDuration(modId, Objects.requireNonNull(durationMillis));
    }

    /**
     * Removes what the mod set with {@link #setCachingDuration}.
     */
    public static void removeCachingDuration(@NotNull String modId) {
        PlaceholderResultCache.setCachingDuration(modId, null);
    }

    /**
     * @return For how many milliseconds results get used again at the moment. 0 if caching is off.
     */
    public static long getCachingDuration() {
        return PlaceholderResultCache.cachingSettings().durationMillis();
    }

    /**
     * Makes all cached results of the parser unusable, so every text gets parsed again the next time. Only needed if texts must not show old values until the
     * {@linkplain #getCachingDuration() caching duration} is over, for example after something got loaded that placeholders couldn't find before.
     *
     * <ul>
     *     <li>Files and content from the web stay loaded. {@link de.keksuccino.persephone.placeholder.placeholders.Placeholders#clearLoadedContent()} is for them.</li>
     *     <li>To read a value right after changing it, use a {@link FreshValuesScope}, which only affects the current thread.</li>
     *     <li>All mods share the cached results, so calling this every frame would make the texts of all mods expensive.</li>
     * </ul>
     */
    public static void clearCachedResults() {
        PlaceholderResultCache.clearResults();
    }

    // ---------------------------------------- Extending the Parser ----------------------------------------

    /**
     * Adds a function that changes texts before or after their placeholders get replaced. Processors run in the order they got added.
     *
     * <p>They run for the texts of <b>all mods</b>, so only use them for own syntax that never shows up in normal texts. They have to be fast and thread-safe, should return exactly
     * the instance they got if they change nothing, and must not throw exceptions. If a processor caches its results, the cache should have space for several texts with {@link #MAX_TEXT_LENGTH}.
     * Call {@link #clearCachedResults()} if a processor depends on more than the text and that changed.</p>
     *
     * <p>{@link ParsingProcessorTiming#BEFORE_REPLACING_PLACEHOLDERS} processors run on every text that is not too long to get parsed and has no cached result.
     * They also run on the values of parameters, before the placeholders in these values get replaced.</p>
     *
     * <p>{@link ParsingProcessorTiming#AFTER_REPLACING_PLACEHOLDERS} processors only run on texts that contain placeholders or variables (see {@link #containsPlaceholders(String)}).
     * They also run on the values of parameters that contain placeholders or variables. Only the conversion of {@code &} formatting codes skips values,
     * so placeholders get the original {@code &} characters.</p>
     *
     * @return The unique ID of the processor, for {@link #removeParsingProcessor(long)}.
     */
    public static long addParsingProcessor(@NotNull ParsingProcessorTiming timing, @NotNull UnaryOperator<String> processor) {
        return ParsingProcessorRegistry.add(timing, processor);
    }

    public static void removeParsingProcessor(long id) {
        ParsingProcessorRegistry.remove(id);
    }

    /**
     * Adds a listener for placeholders that can't get replaced because they only work in the main thread or on the client, for example to show an error to the user.
     *
     * <p>It runs in the thread that tried to replace the placeholder, which mostly isn't the main thread. So use {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} to open a screen or
     * dialog.</p>
     *
     * <p>Every placeholder only gets reported once until the game closes. Add the listener while the game starts, because it never hears about placeholders that got reported before.</p>
     */
    public static void addSkipListener(@NotNull Consumer<Placeholder> listener) {
        SKIP_LISTENERS.add(listener);
    }

    public static void removeSkipListener(@NotNull Consumer<Placeholder> listener) {
        SKIP_LISTENERS.remove(listener);
    }

    static void notifySkipListeners(@NotNull Placeholder placeholder) {
        SKIP_LISTENERS.notifyAbout(placeholder);
    }

    // ---------------------------------------- Text Length ----------------------------------------

    /**
     * If parses with length limit answer the text with {@link #getTextTooLongMessage()}, so if it is longer than {@link #MAX_TEXT_LENGTH}.
     */
    static boolean isTooLongToParse(@NotNull String text) {
        return text.length() > MAX_TEXT_LENGTH;
    }

    /**
     * The error text for texts that are too long to parse (see {@link #isTooLongToParse(String)}), translated into the current language,
     * with {@link #MAX_TEXT_LENGTH} as argument.
     *
     * <p>Too long texts get parsed every frame like all other texts, and in every thread, so the message only gets translated again when the
     * language changed. The game replaces its {@link Language} instance as a whole when the game language or the resource packs change, so
     * checking for the same instance is enough. The translation gets read from that same instance, which never changes after loading, so
     * this is safe in every thread. Threads that translate at the same time for the same language get equal texts, and the result of the
     * last one gets kept.</p>
     */
    @NotNull
    static String getTextTooLongMessage() {
        Language language = Language.getInstance();
        LocalizedMessage cached = textTooLongMessage;
        // A weak reference, so the message doesn't keep an old language with all of its translations alive
        if ((cached != null) && (cached.language().get() == language)) return cached.message();
        String translation = language.getOrDefault(TEXT_TOO_LONG_LOCALIZATION_KEY);
        String message;
        try {
            message = String.format(translation, Translations.formatNumber(MAX_TEXT_LENGTH, language));
        } catch (IllegalFormatException ex) {
            // A translation with a broken format (from a resource pack, for example) gets shown as it is
            message = translation;
        }
        textTooLongMessage = new LocalizedMessage(new WeakReference<>(language), message);
        return message;
    }

    /**
     * When a processor of {@link #addParsingProcessor} runs. Processors of both kinds also run on the values of parameters.
     */
    public enum ParsingProcessorTiming {

        /**
         * Runs on every text that has no cached result, also on texts without placeholders. Placeholders that the processor adds get replaced too.
         */
        BEFORE_REPLACING_PLACEHOLDERS,
        /**
         * Only runs on texts that had placeholders or variables in them, see {@link PlaceholderParser#containsPlaceholders(String)}. Placeholders that the processor adds to a text don't get replaced
         * anymore.
         */
        AFTER_REPLACING_PLACEHOLDERS

    }

    private record LocalizedMessage(@NotNull WeakReference<Language> language, @NotNull String message) {
    }

}
