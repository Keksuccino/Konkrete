package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A piece of the text of a cue: a tag with everything inside of it, plain text, or a timestamp. The nodes of a cue are a tree like the elements of a web page, and {@link Type#ROOT} is the whole cue (section 6.4 of the
 * specification).
 */
public final class CueNode {

    /** There is no timestamp that could matter. */
    private static final long NEVER = Long.MAX_VALUE;

    private final Type type;
    private final String value;
    private final List<String> classes;
    private final String language;
    private final long time;
    @Nullable
    private final CueNode parent;
    private final List<CueNode> children = new ArrayList<>(2);
    private final int position;
    /** The number of the element. -1 for text and timestamps. */
    private final int index;
    /** The time after which the node is in the past, and the one before which it's in the future. */
    private long pastAfter = NEVER;
    private long futureUntil = -1L;

    CueNode(@NotNull Type type, @NotNull String value, @NotNull List<String> classes, @NotNull String language, long time, @Nullable CueNode parent, int index) {
        this.type = type;
        this.value = value;
        this.classes = classes;
        this.language = language;
        this.time = time;
        this.parent = parent;
        this.index = index;
        this.position = (parent != null) ? parent.children.size() : 0;
        if (parent != null) parent.children.add(this);
    }

    @NotNull
    public Type getType() {
        return this.type;
    }

    /**
     * The text itself, or the name of a voice. Empty for everything else.
     */
    @NotNull
    public String getValue() {
        return this.value;
    }

    /**
     * What stands behind the points of a tag, like {@code loud} and {@code yellow} in {@code <c.loud.yellow>}.
     */
    @NotNull
    public List<String> getClasses() {
        return this.classes;
    }

    /**
     * The language of the text as a tag like {@code en-US}. Empty if it's unknown. It can be anything, because it stands like this in the file.
     */
    @NotNull
    public String getLanguage() {
        return this.language;
    }

    /**
     * Null for the root.
     */
    @Nullable
    public CueNode getParent() {
        return this.parent;
    }

    @NotNull
    public List<CueNode> getChildren() {
        return this.children;
    }

    /**
     * The index in the children of the parent.
     */
    public int getPosition() {
        return this.position;
    }

    /**
     * If it's a tag or the root, so it can have a style. Everything else is text or a timestamp.
     */
    public boolean isElement() {
        return this.index >= 0;
    }

    /**
     * The number of an element. All elements of a cue have different ones, starting with 0 for the root, in the order of the text.
     */
    public int getIndex() {
        return this.index;
    }

    /**
     * If the time of the element is over (section 8.2.2): there is a timestamp behind it that is over.
     *
     * @param time In milliseconds.
     */
    public boolean isPast(long time) {
        return time > this.pastAfter;
    }

    /**
     * If the time of the element hasn't come: there is a timestamp in front of it that still comes. An element without any timestamps around it is neither in the past nor in the future.
     */
    public boolean isFuture(long time) {
        return time < this.futureUntil;
    }

    /**
     * When {@link #isPast} or {@link #isFuture} change for this element or anything in it, after a time.
     *
     * @return In milliseconds. {@link Long#MAX_VALUE} if they stay the same.
     */
    public long getNextChange(long time) {
        long next = NEVER;
        if (time < this.futureUntil) next = this.futureUntil;
        if ((time <= this.pastAfter) && (this.pastAfter != NEVER)) next = Math.min(next, this.pastAfter + 1L);
        for (CueNode child : this.children) {
            if (child.isElement()) next = Math.min(next, child.getNextChange(time));
        }
        return next;
    }

    /**
     * Finds the timestamps that matter for every element. Only for the root, after the tree is complete.
     */
    void resolveTimes() {
        this.resolveFuture(-1L);
        this.resolvePast(NEVER);
    }

    /**
     * @param latest The largest timestamp in front of this node.
     * @return The same with everything in this node.
     */
    private long resolveFuture(long latest) {
        if (this.type == Type.TIMESTAMP) return Math.max(latest, this.time);
        this.futureUntil = latest;
        for (CueNode child : this.children) latest = child.resolveFuture(latest);
        return latest;
    }

    /**
     * Goes backwards.
     *
     * @param earliest The smallest timestamp behind this node.
     * @return The same with everything in this node.
     */
    private long resolvePast(long earliest) {
        if (this.type == Type.TIMESTAMP) return Math.min(earliest, this.time);
        this.pastAfter = earliest;
        for (int i = this.children.size() - 1; i >= 0; i--) earliest = this.children.get(i).resolvePast(earliest);
        return earliest;
    }

    /**
     * What a node stands for. The name is the one of its tag, which is also its name in style sheets.
     */
    public enum Type {

        /** The whole cue. */
        ROOT(null),
        /** Only there for its classes. */
        CLASS("c"),
        ITALIC("i"),
        BOLD("b"),
        UNDERLINE("u"),
        /** A text with an explanation above it, for example how Japanese characters get pronounced. Everything in it that isn't {@link #RUBY_TEXT} is the text below. */
        RUBY("ruby"),
        RUBY_TEXT("rt"),
        /** What a person says. */
        VOICE("v"),
        /** Text in another language. */
        LANGUAGE("lang"),
        TEXT(null),
        TIMESTAMP(null);

        @Nullable
        private final String tag;

        Type(@Nullable String tag) {
            this.tag = tag;
        }

        /**
         * NULL if there is no tag for it.
         */
        @Nullable
        public String getTag() {
            return this.tag;
        }

        /**
         * @return NULL for unknown tags, which get ignored.
         */
        @Nullable
        static Type ofTag(@NotNull String tag) {
            return switch (tag) {
                case "c" -> CLASS;
                case "i" -> ITALIC;
                case "b" -> BOLD;
                case "u" -> UNDERLINE;
                case "ruby" -> RUBY;
                case "rt" -> RUBY_TEXT;
                case "v" -> VOICE;
                case "lang" -> LANGUAGE;
                default -> null;
            };
        }

    }

}
