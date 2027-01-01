package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * The parsing processors of {@link PlaceholderParser}, see {@link PlaceholderParser#addParsingProcessor(PlaceholderParser.ParsingProcessorTiming, UnaryOperator)}.
 *
 * <p>Registration mutates the ordered maps only while holding their lock, then publishes both processor phases as
 * one immutable volatile snapshot. A parser can therefore retain one coherent revision without holding a lock
 * while integration code executes.</p>
 */
final class ParsingProcessorRegistry {

    /** Processor IDs start at 1, so this never matches a processor. */
    static final long NO_PROCESSOR_ID = 0L;

    private static final Object REGISTRATION_LOCK = new Object();
    private static final Map<Long, UnaryOperator<String>> BEFORE_REPLACING_PLACEHOLDERS = new LinkedHashMap<>();
    private static final Map<Long, UnaryOperator<String>> AFTER_REPLACING_PLACEHOLDERS = new LinkedHashMap<>();
    private static long processorId = 0L;
    private static long revision = 0L;
    private static volatile Snapshot snapshot = new Snapshot(0L, new RegisteredProcessor[0], new RegisteredProcessor[0]);

    private ParsingProcessorRegistry() {
    }

    static long add(@NotNull PlaceholderParser.ParsingProcessorTiming timing, @NotNull UnaryOperator<String> processor) {
        Objects.requireNonNull(timing);
        Objects.requireNonNull(processor);
        synchronized (REGISTRATION_LOCK) {
            long id = Math.incrementExact(processorId);
            processorId = id;
            if (timing == PlaceholderParser.ParsingProcessorTiming.BEFORE_REPLACING_PLACEHOLDERS) {
                BEFORE_REPLACING_PLACEHOLDERS.put(id, processor);
            } else {
                AFTER_REPLACING_PLACEHOLDERS.put(id, processor);
            }
            publishSnapshotLocked();
            return id;
        }
    }

    static void remove(long id) {
        synchronized (REGISTRATION_LOCK) {
            boolean removedBefore = BEFORE_REPLACING_PLACEHOLDERS.remove(id) != null;
            boolean removedAfter = AFTER_REPLACING_PLACEHOLDERS.remove(id) != null;
            if (removedBefore || removedAfter) publishSnapshotLocked();
        }
    }

    @NotNull
    static Snapshot snapshot() {
        return snapshot;
    }

    private static void publishSnapshotLocked() {
        RegisteredProcessor[] beforeReplacement = createProcessorArray(BEFORE_REPLACING_PLACEHOLDERS);
        RegisteredProcessor[] afterReplacement = createProcessorArray(AFTER_REPLACING_PLACEHOLDERS);
        long newRevision = Math.incrementExact(revision);
        revision = newRevision;
        snapshot = new Snapshot(newRevision, beforeReplacement, afterReplacement);
    }

    @NotNull
    private static RegisteredProcessor[] createProcessorArray(@NotNull Map<Long, UnaryOperator<String>> processors) {
        return processors.entrySet().stream().map(processor -> new RegisteredProcessor(processor.getKey(), processor.getValue())).toArray(RegisteredProcessor[]::new);
    }

    private record RegisteredProcessor(long id, @NotNull UnaryOperator<String> processor) {
    }

    /**
     * Never changed after it got published. The revision grows with every change, so caches can tell which processors produced their content.
     */
    record Snapshot(long revision, @NotNull RegisteredProcessor[] beforeReplacement, @NotNull RegisteredProcessor[] afterReplacement) {

        @NotNull
        String processBeforeReplacement(@NotNull String in) {
            for (RegisteredProcessor processor : this.beforeReplacement) {
                in = processor.processor().apply(in);
            }
            return in;
        }

        /**
         * @param skippedProcessorId The ID of a processor to skip, or {@link #NO_PROCESSOR_ID}.
         * @param references If the text has a {@code $$} reference. Without one, the processor for variables doesn't have to search the whole text again.
         * @param variables The local variables of the parse. They get resolved together with the variables of mods, because a value must never get searched for references again.
         */
        @NotNull
        String processAfterReplacement(@NotNull String in, long skippedProcessorId, boolean references, @NotNull LocalVariables variables) {
            for (RegisteredProcessor processor : this.afterReplacement) {
                if (processor.id() == skippedProcessorId) continue;
                if (processor.id() == PlaceholderParser.VARIABLE_PROCESSOR_ID) {
                    if (references) in = VariableReferences.resolve(in, variables);
                } else {
                    in = processor.processor().apply(in);
                }
            }
            return in;
        }

    }

}
