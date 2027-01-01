package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.util.BoundedConcurrentCache;
import de.keksuccino.persephone.util.LogCooldownTracker;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Replaces the placeholders of texts and of parameter values, see {@link PlaceholderParser}.
 *
 * <p>A parse of a text goes through these steps. The values of parameters go through the same steps when their placeholder gets replaced:</p>
 * <ol>
 *     <li>A cached result of the text gets returned (see {@link PlaceholderResultCache}), unless the parse runs inside a {@link FreshValuesScope}.</li>
 *     <li>The BEFORE processors run on it. If it contains no placeholders and no {@code $$} references after that (see {@link #passesGate(String)}),
 *     it gets returned as it is, without running the AFTER processors.</li>
 *     <li>Its {@link PlaceholderTemplate} gets replaced. The result gets replaced again and again, until a pass doesn't change it anymore,
 *     because placeholders can return placeholders.</li>
 *     <li>The AFTER processors run on it. Values skip the formatting-code conversion, so placeholders get their values with the original
 *     {@code &} characters (URLs and file paths need them). The text they end up in still gets converted.</li>
 *     <li>The result gets cached, also inside a {@link FreshValuesScope}, so rendering gets the fresh result too. Results that contain placeholders
 *     that got skipped because they can only get replaced on the main thread don't get cached. Values that replaced a placeholder evaluated
 *     per occurrence don't get cached either, so every occurrence of them gets its own value.</li>
 * </ol>
 *
 * <p>Every pass goes from the last placeholder of its text to the first one. The parameters of a placeholder get replaced in the order they have in the text.</p>
 *
 * <p>Identical placeholders of one parse get replaced once and share their replacement, across all values and passes
 * (the memo of {@link EvaluationState}). Placeholders that get evaluated per occurrence (see {@link Placeholder#isEvaluatedPerOccurrence(DeserializedPlaceholderString)})
 * and placeholders with such a placeholder in their parameters get replaced at every occurrence instead.</p>
 *
 * <p>Previews (see {@link PlaceholderParser#preview(String)}) keep all placeholders that don't work where the game is right now, also the ones that other placeholders return. They count as skipped, like
 * placeholders that only work on the main thread, so their results never get cached.</p>
 *
 * <p>Whether a parse runs inside a {@link FreshValuesScope} gets read once, when its {@link ParsingContext} gets created, and holds for all of
 * its values and passes. A parse that a placeholder starts itself through {@link PlaceholderParser} while it gets replaced gets a
 * context of its own, but in the same thread, so it reads the same scope. The memo, compiled templates and the cache of
 * {@link #passesGate(String)} only depend on the text, so they stay in use inside a scope.</p>
 *
 * <p>{@link LocalVariables} get resolved by the same AFTER processor as the variables of mods, also in everything that placeholders return. Results they could have changed never get shared with other
 * parses. Whether that's the case is only known after replacing the placeholders, because these can return {@code $$} references too, so every parse keeps track of it, see
 * {@link EvaluationState#references}. The memo belongs to one parse, and templates don't contain values of variables, so both stay in use.</p>
 */
final class PlaceholderEvaluator {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final long LOG_COOLDOWN_MS = 10000;
    private static final int LOG_COOLDOWN_MAX_ENTRIES = 256;
    // Errors of placeholders whose parameters can't be read contain their raw text, which can be as long as a whole text, see PlaceholderParser#MAX_TEXT_LENGTH.
    // An error heavier than this would never get its cooldown and get logged every frame.
    private static final long LOG_COOLDOWN_MAX_WEIGHT = 1_048_576L;
    // Every text that gets parsed goes through this cache on every parse, also texts without placeholders. Screens parse their texts in the same order every frame,
    // so with first-in-first-out eviction, a cache with fewer entries than a screen has texts evicts every entry before its next lookup.
    private static final int CONTAINS_PLACEHOLDERS_MAX_ENTRIES = 8192;
    // Sized for PlaceholderParser#MAX_TEXT_LENGTH, see there
    private static final long CONTAINS_PLACEHOLDERS_MAX_WEIGHT = 2_097_152L;
    private static final long CACHE_ENTRY_OVERHEAD_WEIGHT = 64L;
    private static final int MIN_LENGTH_FOR_PARSING = 8;
    private static final int PASSES_BEFORE_CYCLE_CHECK = 100;
    private static final int MAX_BUILDER_CAPACITY = Integer.MAX_VALUE - 8;

    // String length is measured in retained UTF-16 code units, with a fixed allowance for each entry's objects.
    static final LogCooldownTracker LOG_COOLDOWN = new LogCooldownTracker(LOG_COOLDOWN_MS, LOG_COOLDOWN_MAX_ENTRIES, LOG_COOLDOWN_MAX_WEIGHT);
    static final BoundedConcurrentCache<String, Boolean> CONTAINS_PLACEHOLDERS = new BoundedConcurrentCache<>(CONTAINS_PLACEHOLDERS_MAX_ENTRIES, CONTAINS_PLACEHOLDERS_MAX_WEIGHT, (text, ignored) -> CACHE_ENTRY_OVERHEAD_WEIGHT + text.length());

    private PlaceholderEvaluator() {
    }

    /**
     * Creates the context of a new parse. It holds everything that must stay the same for the whole parse, including whether it may read
     * cached results, which depends on the {@link FreshValuesScope} of the current thread at this moment.
     */
    @NotNull
    static ParsingContext createParsingContext(@NotNull LocalVariables variables, boolean preserveFormattingCodes, boolean limitTextLength) {
        ParsingProcessorRegistry.Snapshot processors = ParsingProcessorRegistry.snapshot();
        PlaceholderResultCache.CachingSettings caching = PlaceholderResultCache.cachingSettings();
        long cachingDurationMillis = preserveFormattingCodes ? 0L : caching.durationMillis();
        boolean cachePlaceholders = cachingDurationMillis > 0L;
        // Code inside a fresh-values scope reads values right after changing them, so its parses must not read results cached for rendering. They still store their results.
        // The scope only gets checked while caching is on, so parses without caching never pay for it.
        boolean readCachedResults = cachePlaceholders && !FreshValuesScope.isActive();
        return new ParsingContext(processors, variables, caching.revision(), cachePlaceholders, readCachedResults, cachingDurationMillis, preserveFormattingCodes, limitTextLength);
    }

    /**
     * See {@link PlaceholderParser#containsPlaceholders(String)}.
     */
    static boolean containsPlaceholders(@Nullable String in) {
        if (in == null) return false;
        if ((in.length() >= MIN_LENGTH_FOR_PARSING) && PlaceholderScanner.containsPlaceholderStart(in)) return true;
        return containsVariableReference(in);
    }

    /**
     * Checks if the text contains {@code $$} followed by at least one character, which is the shortest possible {@code $$name} reference.
     * Variable names can contain any character, so this doesn't check the name itself.
     */
    private static boolean containsVariableReference(@NotNull String in) {
        // Only the first "$$" needs a check: if nothing follows it, it ends the text, so there is no other "$$" after it
        int prefixIndex = in.indexOf(VariableReferences.PREFIX);
        return (prefixIndex != -1) && ((prefixIndex + VariableReferences.PREFIX.length()) < in.length());
    }

    /**
     * If the text needs to get parsed, so if it contains placeholders or {@code $$} references (see {@link #containsPlaceholders(String)}).
     * The answers for longer texts get cached, because looking up the same text instance again is far cheaper than scanning it again.
     */
    static boolean passesGate(@NotNull String text) {
        // Texts this short can only contain variable references, and checking them directly is cheaper than a cache lookup
        if (text.length() < MIN_LENGTH_FOR_PARSING) return containsVariableReference(text);
        Boolean containsPlaceholders = CONTAINS_PLACEHOLDERS.get(text);
        if (containsPlaceholders == null) {
            containsPlaceholders = containsPlaceholders(text);
            CONTAINS_PLACEHOLDERS.put(text, containsPlaceholders);
        }
        return containsPlaceholders;
    }

    /**
     * Replaces the placeholders of a text or of the value of a parameter, see the class comment.
     *
     * @param text The text before any processor ran on it.
     * @param slot The compiled parameter, if the text is the raw value of a parameter of a {@link PlaceholderTemplate}.
     * @param value If the text is the value of a parameter.
     * @param context The context of the parse, which is the context of the state if there is one.
     * @param state The state of the running parse, or null if this starts a new parse.
     */
    @NotNull
    static String replacePlaceholders(@NotNull String text, @Nullable PlaceholderTemplate.ParameterSlot slot, boolean value, @NotNull ParsingContext context, @Nullable EvaluationState state) {

        if (context.limitTextLength() && PlaceholderParser.isTooLongToParse(text)) return PlaceholderParser.getTextTooLongMessage();

        // Compiled values without placeholders or $$ references never get their result cached, so they skip the lookup.
        // Cache hits deliberately skip BEFORE processors, so insertion must use this exact pre-processor key too.
        // Inside a fresh-values scope, the lookup gets skipped, but the result still gets stored at the end.
        boolean plainValue = (slot != null) && (slot.template == null);
        if (context.readCachedResults() && !plainValue) {
            PlaceholderResultCache.CachedResult cached = PlaceholderResultCache.get(text, value, context);
            if (cached != null) {
                // The text around this value contains what the references got replaced with
                if ((state != null) && cached.references()) state.references = true;
                return cached.result();
            }
        }

        String processed = context.processors().processBeforeReplacement(text);

        PlaceholderTemplate template;
        if ((slot != null) && slot.isProcessedText(processed)) {
            if (slot.template == null) return processed;
            template = slot.template;
        } else {
            if (!passesGate(processed)) return processed;
            template = PlaceholderTemplate.get(processed, context);
        }

        if (state == null) state = new EvaluationState(context);
        int skips = state.skips;
        int perOccurrenceReplacements = state.perOccurrenceReplacements;
        String result = replaceTemplate(template, state);

        // The processor for variables sees the same references, because only the one for formatting codes runs before it, which never adds or removes a $
        boolean references = containsVariableReference(result);
        if (references) state.references = true;
        result = context.processors().processAfterReplacement(result, (value || context.preserveFormattingCodes()) ? PlaceholderParser.FORMATTING_CODE_PROCESSOR_ID : ParsingProcessorRegistry.NO_PROCESSOR_ID, references, context.variables());

        // The main thread must never get a result that still contains placeholders that got skipped because they can only get replaced on the main thread.
        // Values that replaced a placeholder evaluated per occurrence don't get cached either, or the next occurrence of the same value would get the same result.
        // Whole texts still keep their per-occurrence values for the caching duration. The counters include nested values and later passes, because they only grow.
        boolean cacheable = (state.skips == skips) && (!value || (state.perOccurrenceReplacements == perOccurrenceReplacements));
        // Results that local variables could have changed are wrong for all other parses
        if (state.references && !context.variables().isEmpty()) cacheable = false;
        if (context.cachePlaceholders() && cacheable) PlaceholderResultCache.put(text, result, value, state.references, context);

        return result;

    }

    /**
     * See {@link PlaceholderParser#preview(String)}.
     */
    @NotNull
    static PlaceholderPreview preview(@NotNull String text) {
        // Cached results come from texts that really get shown, which also replace the placeholders that don't work right now
        ParsingContext context = createParsingContext(LocalVariables.EMPTY, false, true).withoutCachedResults();
        EvaluationState state = new EvaluationState(context);
        state.unavailable = new ArrayList<>();
        String result = replacePlaceholders(text, null, false, context, state);
        return new PlaceholderPreview(result, List.copyOf(new LinkedHashSet<>(state.unavailable)));
    }

    /**
     * Replaces one placeholder found by {@link PlaceholderParser#findPlaceholders(String)}, see {@link ParsedPlaceholder#getReplacement()}.
     * Every replacement is a parse of its own.
     */
    @NotNull
    static String replaceParsedPlaceholder(@NotNull ParsedPlaceholder parsed, @NotNull Placeholder placeholder) {
        String raw = parsed.placeholderString;
        if (!placeholder.checkAsync()) return raw;
        Map<String, String> params = parsed.getParameters();
        if (params == null) return raw;
        EvaluationState state = new EvaluationState(createParsingContext(LocalVariables.EMPTY, false, true));
        DeserializedPlaceholderString dps = new DeserializedPlaceholderString(parsed.getIdentifier(), null, raw);
        for (Map.Entry<String, String> parameter : params.entrySet()) {
            dps.params.put(parameter.getKey(), replacePlaceholders(parameter.getValue(), null, true, state.context, state));
        }
        return getReplacement(placeholder, dps, state);
    }

    /**
     * Replaces the template, then parses the result again and again until a pass doesn't change it anymore.
     *
     * <p>There is deliberately no limit for the number of passes, complex texts can need many of them. Placeholders that return each other in a cycle
     * would never stop, and their text can double in every pass. All placeholders of a parse keep their replacement (see {@link EvaluationState#memo}),
     * so if more passes in a row than there are known placeholders only replaced known ones, at least one of them has to contain itself. That's where this stops.
     * It also stops at a text that an earlier pass already returned, for cycles with placeholders that don't get remembered because their parameters contain skipped ones.
     * Only placeholders evaluated per occurrence can still get out of a cycle, so texts with them never get stopped.</p>
     */
    @NotNull
    private static String replaceTemplate(@NotNull PlaceholderTemplate template, @NotNull EvaluationState state) {
        String text = template.source;
        int perOccurrenceReplacements = state.perOccurrenceReplacements;
        int passes = 1;
        int passesWithoutEvaluations = 0;
        int evaluations = state.evaluations;
        Set<String> earlierTexts = null;
        String result = replacePass(template, state);
        while (!result.equals(text)) {
            text = result;
            // Without a placeholder start, the next pass can't change anything
            if (!PlaceholderScanner.containsPlaceholderStart(text)) break;
            passesWithoutEvaluations = (state.evaluations == evaluations) ? (passesWithoutEvaluations + 1) : 0;
            evaluations = state.evaluations;
            if (passesWithoutEvaluations > ((state.memo != null) ? state.memo.size() : 0)) {
                logCycle(template);
                break;
            }
            if ((++passes > PASSES_BEFORE_CYCLE_CHECK) && (state.perOccurrenceReplacements == perOccurrenceReplacements)) {
                if (earlierTexts == null) earlierTexts = new HashSet<>();
                if (!earlierTexts.add(text)) {
                    logCycle(template);
                    break;
                }
            }
            // Pass results are new texts that often change from parse to parse, so caching their templates would only push
            // stable templates out of the cache, and hashing long new texts for a lookup takes longer than compiling them
            result = replacePass(PlaceholderTemplate.compile(text, state.context), state);
        }
        return result;
    }

    private static void logCycle(@NotNull PlaceholderTemplate template) {
        logError("[PERSEPHONE] Stopped replacing placeholders that return each other in a cycle: " + template.source, null);
    }

    /**
     * Replaces every node of the template once and puts the replacements between the text of the template, by position.
     *
     * @return The source of the template if nothing got replaced.
     */
    @NotNull
    private static String replacePass(@NotNull PlaceholderTemplate template, @NotNull EvaluationState state) {
        String source = template.source;
        PlaceholderTemplate.Node[] nodes = template.nodes;
        int count = nodes.length;
        if (count == 0) return source;
        String[] replacements = new String[count];
        boolean replaced = false;
        long length = source.length();
        // EvaluationState#unavailableIndex only works if this goes from the last placeholder to the first one
        for (int i = count - 1; i >= 0; i--) {
            PlaceholderTemplate.Node node = nodes[i];
            String replacement = replaceNode(node, state);
            replacements[i] = replacement;
            if (replacement != node.raw) replaced = true;
            length += replacement.length() - (node.end - node.start);
        }
        if (!replaced) return source;
        if ((count == 1) && (nodes[0].start == 0) && (nodes[0].end == source.length())) return replacements[0];
        StringBuilder builder = new StringBuilder((int) Math.min(length, MAX_BUILDER_CAPACITY));
        int position = 0;
        for (int i = 0; i < count; i++) {
            PlaceholderTemplate.Node node = nodes[i];
            builder.append(source, position, node.start).append(replacements[i]);
            position = node.end;
        }
        return builder.append(source, position, source.length()).toString();
    }

    @NotNull
    private static String replaceNode(@NotNull PlaceholderTemplate.Node node, @NotNull EvaluationState state) {
        if (state.memo != null) {
            String memoized = state.memo.get(node.raw);
            if (memoized != null) return memoized;
        }
        if ((state.unavailable != null) && !node.placeholder.isAvailable()) {
            state.unavailable.add(state.unavailableIndex, node.placeholder);
            state.skips++;
            return node.raw;
        }
        if (!node.placeholder.checkAsync()) {
            state.skips++;
            return node.raw;
        }
        int skips = state.skips;
        int perOccurrenceReplacements = state.perOccurrenceReplacements;
        int unavailableIndex = state.unavailableIndex;
        int laterUnavailable = (state.unavailable != null) ? (state.unavailable.size() - unavailableIndex) : 0;
        DeserializedPlaceholderString dps = new DeserializedPlaceholderString(node.identifier, null, node.raw);
        for (PlaceholderTemplate.ParameterSlot slot : node.params) {
            dps.params.put(slot.name, replacePlaceholders(slot.raw, slot, true, state.context, state));
            // The next parameter stands behind this one, but still in front of everything after the placeholder
            if (state.unavailable != null) state.unavailableIndex = state.unavailable.size() - laterUnavailable;
        }
        state.unavailableIndex = unavailableIndex;
        // Without all of its values, the result would be wrong. The placeholder could also parse its values again itself, which would replace the ones that must not get replaced.
        if ((state.unavailable != null) && (state.skips != skips)) return node.raw;
        String replacement = getReplacement(node.placeholder, dps, state);
        // Replacements that depend on their occurrence or contain skipped placeholders must not get shared
        if ((state.skips == skips) && (state.perOccurrenceReplacements == perOccurrenceReplacements)) {
            if (state.memo == null) state.memo = new HashMap<>();
            state.memo.put(node.raw, replacement);
        }
        return replacement;
    }

    /**
     * Asks the placeholder for its replacement. A placeholder that fails or returns null keeps its raw text.
     */
    @NotNull
    private static String getReplacement(@NotNull Placeholder placeholder, @NotNull DeserializedPlaceholderString dps, @NotNull EvaluationState state) {
        // The placeholder can change its instance, so the raw text and the identifier have to be read before
        String raw = dps.placeholderString;
        String identifier = dps.placeholderIdentifier;
        state.evaluations++;
        try {
            if (placeholder.isEvaluatedPerOccurrence(dps)) state.perOccurrenceReplacements++;
            String replacement = placeholder.getReplacementFor(dps);
            return (replacement != null) ? replacement : raw;
        } catch (Exception ex) {
            logError("[PERSEPHONE] Failed to replace placeholder: " + identifier, ex);
            return raw;
        }
    }

    /**
     * Logs the error at most once per cooldown, so errors of texts that get parsed every frame don't flood the log.
     * The error text is the cooldown key, so it must not contain anything that changes from parse to parse.
     */
    static void logError(@NotNull String error, @Nullable Exception ex) {
        if (!LOG_COOLDOWN.tryAcquire(error, System.currentTimeMillis())) return;
        if (ex != null) {
            LOGGER.error(error, ex);
        } else {
            LOGGER.error(error);
        }
    }

    /**
     * The state of one parse, shared by all of its values and passes. Only used by the thread that parses.
     */
    static final class EvaluationState {

        @NotNull
        final ParsingContext context;
        /** Replacements of the placeholders of the parse, by raw placeholder text. */
        @Nullable
        HashMap<String, String> memo;
        /** How many placeholders got skipped because they can only get replaced on the main thread, or because this is a preview, and they don't work right now. Only grows. */
        int skips;
        /** How many placeholders got replaced that get evaluated per occurrence. Only grows. */
        int perOccurrenceReplacements;
        /** How many placeholders got asked for their replacement, so without the ones from the memo. Only grows. */
        int evaluations;
        /**
         * If there was a {@code $$} reference in any text or value so far, also in what placeholders returned. Never gets false again, because replacements in the {@link #memo} can contain what a
         * reference got replaced with, and nothing in later values shows that anymore.
         */
        boolean references;

        /** The placeholders that a preview skipped, in the order they have in the text, or null if this isn't a preview. Can have the same one more than once. */
        @Nullable
        List<Placeholder> unavailable;
        /**
         * Where the next skipped placeholder gets inserted into {@link #unavailable}, so the list has the order of the text.
         *
         * <ul>
         *     <li>A pass goes from the last placeholder of its text to the first one. Inserting all of them at the same index puts every one in front of the ones that come later in the text.</li>
         *     <li>The parameters of a placeholder get replaced from the first to the last one. So the index moves behind everything that the parameters before added, and goes back after the last one.</li>
         *     <li>The next pass starts at the same index as the one before. It finds the skipped placeholders that are still in the text again, and adds them in front of the old entries. That's why the
         *     list can have the same one more than once, and only the first one of each counts.</li>
         * </ul>
         */
        int unavailableIndex;

        EvaluationState(@NotNull ParsingContext context) {
            this.context = context;
        }

    }

    /**
     * What stays the same for a whole parse, including all of its values and passes.
     *
     * @param variables The variables that only this parse knows. Parses that placeholders start themselves don't get them.
     * @param cachePlaceholders If results get stored in the {@link PlaceholderResultCache}.
     * @param readCachedResults If results may come from the {@link PlaceholderResultCache}. Only true while caching is on and the parse
     *                          doesn't run inside a {@link FreshValuesScope}. Inside a scope, results still get stored, so rendering gets them too.
     * @param limitTextLength If texts longer than {@link PlaceholderParser#MAX_TEXT_LENGTH} get answered with an error text. This includes the parameters of nested placeholders.
     */
    record ParsingContext(@NotNull ParsingProcessorRegistry.Snapshot processors, @NotNull LocalVariables variables, long cachingRevision, boolean cachePlaceholders, boolean readCachedResults, long cachingDurationMillis, boolean preserveFormattingCodes, boolean limitTextLength) {

        @NotNull
        ParsingContext withoutCachedResults() {
            return new ParsingContext(this.processors, this.variables, this.cachingRevision, this.cachePlaceholders, false, this.cachingDurationMillis, this.preserveFormattingCodes, this.limitTextLength);
        }

    }

}
