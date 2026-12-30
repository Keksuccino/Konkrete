package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * A part of a selector, or a complete one. {@link SelectorParser} makes them.
 */
@FunctionalInterface
interface NodeMatcher {

    /** The universal selector. */
    NodeMatcher ALL = (node, context) -> true;
    /** For things that are valid but never true for the text of a cue, like the position of the mouse. */
    NodeMatcher NONE = (node, context) -> false;

    /**
     * @param node Always an element.
     */
    boolean matches(@NotNull CueNode node, @NotNull Context context);

    /**
     * Something that matches if all matchers do. Every one of them counts as a step, see {@link Context#countStep()}.
     */
    @NotNull
    static NodeMatcher allOf(@NotNull List<NodeMatcher> matchers) {
        if (matchers.size() == 1) return matchers.get(0);
        return (node, context) -> {
            for (NodeMatcher matcher : matchers) {
                if (!context.countStep() || !matcher.matches(node, context)) return false;
            }
            return true;
        };
    }

    /**
     * The same, but a single one is enough.
     */
    @NotNull
    static NodeMatcher anyOf(@NotNull List<NodeMatcher> matchers) {
        if (matchers.size() == 1) return matchers.get(0);
        return (node, context) -> {
            for (NodeMatcher matcher : matchers) {
                if (!context.countStep()) return false;
                if (matcher.matches(node, context)) return true;
            }
            return false;
        };
    }

    /**
     * What a selector needs to know about the cue.
     */
    final class Context {

        /** Way more than what the largest style sheets need for all cues of a frame together. Takes a fraction of a second. */
        private static final int MAX_STEPS = 2_000_000;

        private String cueId = "";
        private long time;
        private int steps;

        /**
         * Goes on with another cue.
         *
         * @param cueId Empty if the cue doesn't have one.
         * @param time The current time on the clock of the text, in milliseconds.
         */
        void setCue(@NotNull String cueId, long time) {
            this.cueId = cueId;
            this.time = time;
        }

        /**
         * Starts counting from the beginning, see {@link #countStep()}.
         */
        void resetSteps() {
            this.steps = 0;
        }

        @NotNull
        String cueId() {
            return this.cueId;
        }

        long time() {
            return this.time;
        }

        /**
         * Has to get called for everything that gets compared. Selectors with many parts can take nearly forever, because every part tries all nodes that the part before it has tried.
         *
         * @return False if it already took too long. Then nothing matches anymore.
         */
        boolean countStep() {
            return this.countSteps(1);
        }

        /**
         * @param count How many steps come next.
         * @return False if there isn't enough time left for all of them, and for nothing else either.
         */
        boolean countSteps(int count) {
            if (count > (MAX_STEPS - this.steps)) {
                this.steps = MAX_STEPS;
                return false;
            }
            this.steps += count;
            return true;
        }

    }

}
