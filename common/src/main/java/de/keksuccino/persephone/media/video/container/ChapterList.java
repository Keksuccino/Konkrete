package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Turns the chapters that a file claims to have into a list with everything that {@link Chapter} promises. Files can have them in the wrong order, several times, with overlapping times or behind the
 * end of the video, and most of them don't tell where their chapters end.
 */
@ApiStatus.Internal
public final class ChapterList {

    /** Broken files can claim to have millions of them. A chapter for every ten seconds of a very long video is still far below this. */
    public static final int MAX_CHAPTERS = 5000;
    /** How deep chapters can be inside of each other. Everything deeper counts as if it was on the last level. */
    public static final int MAX_LEVELS = 8;
    /**
     * A shorter pause between two chapters isn't there on purpose. The times got rounded, or the end is the one of the last picture. Without this, there would be a moment without any chapter in
     * between.
     */
    private static final long MIN_GAP_NANOS = 1_000_000_000L;
    /** Longer names only exist in broken files. */
    private static final int MAX_NAME_LENGTH = 1000;
    private static final Pattern CONTROL_CHARACTERS = Pattern.compile("\\p{Cntrl}+");

    private List<Chapter> source = List.of();
    private long durationNanos;
    private List<Chapter> chapters = List.of();

    /**
     * Returns the finished list. It's still the same one as the last time if nothing changed, so this can get called as often as somebody asks for the chapters.
     *
     * @param chapters Everything that the file has. A chapter that is inside of another one has to come after that and needs a higher level, all others can have any order. The numbers don't matter.
     * {@link Chapter#UNKNOWN_END} means that the file doesn't tell the end. Times below 0 are in front of the start of the video.
     * @param durationNanos Duration of the video, or 0 or less if nobody knows it.
     */
    @NotNull
    public List<Chapter> update(@NotNull List<Chapter> chapters, long durationNanos) {
        if (durationNanos == this.durationNanos && chapters.equals(this.source)) return this.chapters;
        this.source = chapters;
        this.durationNanos = durationNanos;
        List<Chapter> result = new ArrayList<>(Math.min(MAX_CHAPTERS, chapters.size()));
        addAll(createTree(chapters), null, 0, (durationNanos > 0) ? durationNanos : Chapter.UNKNOWN_END, result);
        if (!result.equals(this.chapters)) this.chapters = List.copyOf(result);
        return this.chapters;
    }

    private static List<Node> createTree(List<Chapter> chapters) {
        List<Node> roots = new ArrayList<>();
        // The last chapter of every level. The next one of a higher level is inside of it
        Node[] open = new Node[MAX_LEVELS];
        int openLevels = 0;
        for (Chapter chapter : chapters.subList(0, Math.min(MAX_CHAPTERS, chapters.size()))) {
            int level = Math.max(0, Math.min(chapter.level(), Math.min(openLevels, MAX_LEVELS - 1)));
            Node node = new Node(chapter);
            ((level == 0) ? roots : open[level - 1].children).add(node);
            open[level] = node;
            openLevels = level + 1;
        }
        return roots;
    }

    /**
     * Adds chapters that are next to each other, together with everything inside of them.
     *
     * @param parent The chapter around them, or NULL.
     * @param from Where the chapter around them starts, or the video.
     * @param until Where it ends.
     */
    private static void addAll(List<Node> nodes, @Nullable Chapter parent, long from, long until, List<Chapter> result) {
        nodes.sort(Comparator.comparingLong(node -> node.start));
        for (int i = 0; i < nodes.size(); i++) {
            Node node = nodes.get(i);
            // Of several ones that start at the same time or before the first moment that counts, only one can be there
            for (; i + 1 < nodes.size() && nodes.get(i + 1).start <= Math.max(from, node.start); i++) {
                Node next = nodes.get(i + 1);
                if (next.start == node.start) next.takeOver(node);
                node = next;
            }
            long start = Math.max(from, node.start);
            if (start >= until) return;
            long next = (i + 1 < nodes.size()) ? Math.min(until, nodes.get(i + 1).start) : until;
            long end = node.getEnd();
            if (end <= start) continue;
            if (end > next - MIN_GAP_NANOS) end = next;
            // What is inside of the credits belongs to the credits
            ChapterType type = (node.type == ChapterType.CONTENT && parent != null) ? parent.type() : node.type;
            Chapter chapter = new Chapter(result.size() + 1, (parent != null) ? parent.level() + 1 : 0, start, end, type, node.names);
            result.add(chapter);
            if (!node.children.isEmpty()) addAll(node.children, chapter, start, end, result);
        }
    }

    /**
     * A chapter with everything inside of it.
     */
    private static final class Node {

        private final long start;
        private long end;
        private ChapterType type;
        private List<Chapter.Name> names;
        private final List<Node> children = new ArrayList<>();

        private Node(Chapter chapter) {
            this.start = chapter.startNanos();
            this.end = chapter.endNanos();
            this.type = chapter.type();
            this.names = clean(chapter.names());
        }

        /**
         * Names are a single line of text, no matter what the file has in there.
         */
        private static List<Chapter.Name> clean(List<Chapter.Name> names) {
            List<Chapter.Name> result = new ArrayList<>(names.size());
            for (Chapter.Name name : names) {
                String text = CONTROL_CHARACTERS.matcher(name.text()).replaceAll(" ").strip();
                if (text.length() > MAX_NAME_LENGTH) text = text.substring(0, text.offsetByCodePoints(0, text.codePointCount(0, MAX_NAME_LENGTH)));
                if (!text.isEmpty()) result.add(new Chapter.Name(text, name.language()));
            }
            return result;
        }

        /**
         * Adds what another chapter with the same start knows. If both know something, the other one counts, because it came first.
         */
        private void takeOver(Node other) {
            if (other.end > other.start && other.end != Chapter.UNKNOWN_END) this.end = other.end;
            if (other.type != ChapterType.CONTENT) this.type = other.type;
            if (!other.names.isEmpty()) this.names = other.names;
            this.children.addAll(0, other.children);
        }

        /**
         * Returns {@link Chapter#UNKNOWN_END} if the end can't be right, because it isn't behind the start or some of the inner chapters only start after it.
         */
        private long getEnd() {
            if (this.end <= this.start) return Chapter.UNKNOWN_END;
            for (Node child : this.children) {
                if (child.start >= this.end) return Chapter.UNKNOWN_END;
            }
            return this.end;
        }

    }

}
