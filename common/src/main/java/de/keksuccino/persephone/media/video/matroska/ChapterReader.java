package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterList;
import de.keksuccino.persephone.media.video.container.ChapterType;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.LanguageTags;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the Chapters element (RFC 9559, sections 5.1.7 and 20). {@link ChapterList} has to bring the result in order.<br>
 * A file can have several lists of chapters, which are called editions, for example one with the scenes and one with the songs. Only one of them can be the list of the video.<br><br>
 *
 * <b>Ordered editions</b> have another purpose: they are like a playlist that tells which parts of the video to play in which order, also several times. With linked chapters, there can be parts of
 * other files in between. The demuxer always gives the packets from the start of the file to its end, and never opens another file. That's why the times in an ordered edition don't have to get
 * converted: they are times of this file already, so its chapters are still right as places to jump to. Only the linked ones aren't, because their times belong to the other file. If there is also an
 * edition that isn't ordered, that's the better one, because it describes the file from its start to its end.<br><br>
 *
 * Some elements aren't in the RFC: EditionFlagHidden and ChapterFlagEnabled belong to the specification of control tracks, but many files have them. ChapterSkipType is in the draft of the next version.
 */
final class ChapterReader {

    /** Several times as much as the largest possible list of chapters needs. Going through all the tiny elements that fit into a larger one could take forever. */
    private static final int MAX_SIZE = 16 * 1024 * 1024;
    private static final int MAX_NAMES = 100;
    /** In the order of their numbers. */
    private static final ChapterType[] SKIP_TYPES = {
            ChapterType.CONTENT, ChapterType.OPENING_CREDITS, ChapterType.END_CREDITS, ChapterType.RECAP, ChapterType.NEXT_PREVIEW, ChapterType.PREVIEW, ChapterType.ADVERTISEMENT, ChapterType.INTERMISSION
    };
    /** The language of names that don't have one. Programs leave out values that are the default. */
    private static final String DEFAULT_LANGUAGE = "eng";

    private final EbmlReader reader;
    /** See {@link Demuxer#getStartOffsetNanos()}. */
    private final long startOffset;
    /** If the edition is ordered. Linked chapters only exist there. */
    private final boolean ordered;
    private final List<Chapter> chapters = new ArrayList<>();

    private ChapterReader(EbmlReader reader, long startOffset, boolean ordered) {
        this.reader = reader;
        this.startOffset = startOffset;
        this.ordered = ordered;
    }

    /**
     * Reads the chapters of the best edition in the Chapters element at the position. The element has to be downloaded already.
     *
     * @param startOffset See {@link Demuxer#getStartOffsetNanos()}.
     * @return Empty if there are no chapters or no intact element.
     */
    @NotNull
    static List<Chapter> read(@NotNull EbmlReader reader, long position, long startOffset) throws IOException {
        List<Chapter> best = List.of();
        if (!reader.readChild(position, reader.getEnd()) || reader.getId() != ElementIds.CHAPTERS || reader.getDataSize() > MAX_SIZE) return best;
        int bestPriority = -1;
        long end = reader.getDataEnd();
        long next;
        for (long child = reader.getDataPosition(); reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            if (reader.getId() != ElementIds.EDITION_ENTRY) continue;
            long edition = reader.getDataPosition();
            boolean hidden = false;
            boolean preferred = false;
            boolean ordered = false;
            for (long flag = edition; reader.readChild(flag, next); flag = reader.getDataEnd()) {
                switch (reader.getId()) {
                    case ElementIds.EDITION_FLAG_HIDDEN -> hidden = reader.readUnsigned(0) != 0;
                    case ElementIds.EDITION_FLAG_DEFAULT -> preferred = reader.readUnsigned(0) != 0;
                    case ElementIds.EDITION_FLAG_ORDERED -> ordered = reader.readUnsigned(0) != 0;
                    default -> {}
                }
            }
            // Out of several equal ones, the first one wins (section 20.1.2)
            int priority = (ordered ? 0 : 2) + (preferred ? 1 : 0);
            if (hidden || priority <= bestPriority) continue;
            ChapterReader editionReader = new ChapterReader(reader, startOffset, ordered);
            editionReader.readAtoms(edition, next, 0, 0);
            if (editionReader.chapters.isEmpty()) continue;
            best = editionReader.chapters;
            bestPriority = priority;
        }
        return best;
    }

    /**
     * Reads all chapters (ChapterAtom) that are directly in an edition or in another chapter.
     *
     * @param depth How many elements with chapters are around this one.
     * @param level How many of them are in the list. Chapters can be visible even if the one around them is hidden (section 20.2.5).
     */
    private void readAtoms(long position, long end, int depth, int level) throws IOException {
        long next;
        for (long child = position; this.reader.readChild(child, end) && this.chapters.size() < ChapterList.MAX_CHAPTERS; child = next) {
            next = this.reader.getDataEnd();
            if (this.reader.getId() == ElementIds.CHAPTER_ATOM) this.readAtom(this.reader.getDataPosition(), next, depth, level);
        }
    }

    private void readAtom(long position, long end, int depth, int level) throws IOException {
        // Everything above 63 bits gets negative, and nothing in the file can be that late. A chapter without a start is broken too
        long startTime = -1;
        long endTime = -1;
        boolean visible = true;
        boolean hasChildren = false;
        ChapterType type = ChapterType.CONTENT;
        List<Chapter.Name> names = new ArrayList<>(1);
        long next;
        for (long child = position; this.reader.readChild(child, end); child = next) {
            next = this.reader.getDataEnd();
            switch (this.reader.getId()) {
                case ElementIds.CHAPTER_TIME_START -> startTime = this.reader.readUnsigned(0);
                case ElementIds.CHAPTER_TIME_END -> endTime = this.reader.readUnsigned(-1);
                case ElementIds.CHAPTER_FLAG_HIDDEN -> visible &= this.reader.readUnsigned(0) == 0;
                case ElementIds.CHAPTER_FLAG_ENABLED -> visible &= this.reader.readUnsigned(1) != 0;
                case ElementIds.CHAPTER_SEGMENT_UUID -> {
                    // Nothing in here belongs to this file
                    if (this.ordered) return;
                }
                // The draft wants the type to stay for the following chapters if there is no end. But then forgetting the end of the opening credits would turn the whole video into credits,
                // so it only counts for the chapter itself. That's also the way everything else works for chapters without an end
                case ElementIds.CHAPTER_SKIP_TYPE -> type = SKIP_TYPES[(int) this.reader.readUnsigned(0, 0, SKIP_TYPES.length - 1)];
                case ElementIds.CHAPTER_DISPLAY -> this.readNames(this.reader.getDataPosition(), next, names);
                case ElementIds.CHAPTER_ATOM -> hasChildren = true;
                default -> {}
            }
        }
        visible &= startTime >= 0;
        if (visible) this.chapters.add(new Chapter(0, level, startTime - this.startOffset, (endTime >= 0) ? endTime - this.startOffset : Chapter.UNKNOWN_END, type, names));
        if (hasChildren && depth < ChapterList.MAX_LEVELS) this.readAtoms(position, end, depth + 1, visible ? level + 1 : level);
    }

    /**
     * Reads a ChapterDisplay element: one name, together with all languages that it's right for.
     */
    private void readNames(long position, long end, List<Chapter.Name> names) throws IOException {
        String text = "";
        String country = "";
        List<String> languages = new ArrayList<>(1);
        List<String> languageTags = new ArrayList<>(1);
        for (long child = position; this.reader.readChild(child, end); child = this.reader.getDataEnd()) {
            switch (this.reader.getId()) {
                case ElementIds.CHAPTER_STRING -> text = this.reader.readText();
                case ElementIds.CHAPTER_LANGUAGE -> {
                    if (languages.size() < MAX_NAMES) languages.add(this.reader.readString());
                }
                case ElementIds.CHAPTER_LANGUAGE_BCP_47 -> {
                    if (languageTags.size() < MAX_NAMES) languageTags.add(this.reader.readString());
                }
                case ElementIds.CHAPTER_COUNTRY -> country = this.reader.readString();
                default -> {}
            }
        }
        if (text.isEmpty()) return;
        if (languageTags.isEmpty()) {
            // Nobody knows which language several countries belong to, but that never happens. Normally it's something like "por" and "br"
            for (String language : languages) languageTags.add((country.length() == 2) ? language + "-" + country : language);
        }
        if (languageTags.isEmpty()) languageTags.add(DEFAULT_LANGUAGE);
        for (String language : languageTags) {
            if (names.size() < MAX_NAMES) names.add(new Chapter.Name(text, LanguageTags.normalize(language)));
        }
    }

}
