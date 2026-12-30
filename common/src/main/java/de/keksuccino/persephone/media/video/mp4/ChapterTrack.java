package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.subtitle.tx3g.TimedTextPacket;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterList;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Arrays;

/**
 * A track that contains the chapters of the video (QuickTime File Format, chapter lists). Every sample is a chapter: its time and duration are the ones of the chapter, and its text is the name. The
 * samples look like the ones of subtitles.<br>
 * The times are in the header of the file, so they are always there. The names are somewhere between the pictures and the sound of the video, so in a web video, they can get downloaded much
 * later.<br><br>
 *
 * The samples of a track always follow each other without a gap. If there is time without a chapter, there is a sample without a text. The track leaves these out. Only if none of the samples has a
 * text, all of them are chapters without a name.
 */
final class ChapterTrack {

    /** The size of the text, which is all that a sample without text has. */
    private static final int EMPTY_TEXT_SIZE = 2;
    /** Longer names get cut off anyway, see {@link ChapterList}. Everything behind the text is only about its look. */
    private static final int MAX_READ_SIZE = 4096;

    private final BoxReader reader;
    @Nullable
    private final String language;
    private int size;
    private final long[] starts;
    private final long[] ends;
    private final long[] positions;
    private final int[] sampleSizes;
    private final boolean[] quickTime;
    /** NULL as long as the name isn't downloaded. */
    private final String[] names;

    /**
     * Reads the times of the chapters.
     *
     * @param box Has to be supported, see {@link #isSupported(TrackBox)}.
     * @param startOffset See {@link MediaTracks#getStartOffset()}.
     * @param maxSize Doesn't read more samples than that. Broken files can claim to have billions of them.
     */
    ChapterTrack(@NotNull BoxReader reader, @NotNull Movie movie, @NotNull TrackBox box, long startOffset, int maxSize) throws IOException {
        this.reader = reader;
        this.language = box.toTrackInfo().language();
        SampleTable samples = box.createSampleTable(reader);
        int count = Math.min(maxSize, samples.getCount());
        this.starts = new long[count];
        this.ends = new long[count];
        this.positions = new long[count];
        this.sampleSizes = new int[count];
        this.quickTime = new boolean[count];
        this.names = new String[count];
        long mediaEnd = MediaTime.toNanos((box.getDuration() > 0) ? box.getDuration() : samples.findEnd(), box.getTimeScale());
        EditList edits = box.readEditList(reader, movie.getTimeScale(), mediaEnd);
        if (edits == null) edits = EditList.startingAt(0);
        this.readTimes(box, samples, count, edits.movedBy(startOffset), false);
        if (this.size == 0) this.readTimes(box, samples, count, edits.movedBy(startOffset), true);
    }

    /**
     * Chapter tracks can also contain pictures, or a text in a format that isn't supported.
     */
    static boolean isSupported(@NotNull TrackBox box) {
        return box.getType() == TrackType.SUBTITLES && !box.getDescriptions().isEmpty() && box.getDescription().getSubtitleFormat() == SubtitleFormat.TX3G && box.getTimeScale() > 0;
    }

    /**
     * @param withEmpty If samples without a text are chapters too.
     */
    private void readTimes(TrackBox box, SampleTable samples, int count, EditList edits, boolean withEmpty) throws IOException {
        long editEnd = edits.getEnd(edits.getPartCount() - 1);
        for (int i = 0; i < count && samples.load(i); i++) {
            if (samples.getSize() <= EMPTY_TEXT_SIZE && !withEmpty) continue;
            long duration = samples.getDuration();
            long mediaStart = MediaTime.toNanos(samples.getTime(), box.getTimeScale());
            long mediaEnd = Math.min(editEnd, MediaTime.toNanos(samples.getTime() + duration, box.getTimeScale()));
            long start = edits.toPlayTime(mediaStart);
            long end = (duration > 0) ? edits.toPlayTime(mediaEnd) : Chapter.UNKNOWN_END;
            // The edit list leaves it out
            if (mediaStart >= editEnd || end <= start) continue;
            this.starts[this.size] = start;
            this.ends[this.size] = end;
            this.positions[this.size] = samples.getPosition();
            this.sampleSizes[this.size] = (int) Math.min(MAX_READ_SIZE, samples.getSize());
            this.quickTime[this.size] = isQuickTime(box, samples.getDescription());
            this.size++;
        }
    }

    /**
     * If the samples with a sample entry have the text format of QuickTime.
     *
     * @param number Number of the sample entry, starting with 1. It can be wrong in broken files.
     */
    private static boolean isQuickTime(TrackBox box, int number) {
        SampleDescription description = (number > 0 && number <= box.getDescriptions().size()) ? box.getDescriptions().get(number - 1) : box.getDescription();
        return description.getEntryType() == BoxTypes.TEXT;
    }

    /**
     * Reads the names that are downloaded already and weren't the last time.
     *
     * @return If there is no other name that can still come.
     */
    boolean readNames() throws IOException {
        boolean complete = true;
        for (int i = 0; i < this.size; i++) {
            if (this.names[i] != null) continue;
            boolean cutOff = this.positions[i] > this.reader.getEnd() - this.sampleSizes[i];
            if (!cutOff && this.reader.getAvailableEnd(this.positions[i]) - this.positions[i] < this.sampleSizes[i]) {
                complete = false;
                continue;
            }
            byte[] sample = cutOff ? null : this.reader.readBytes(this.positions[i], this.sampleSizes[i]);
            this.names[i] = (sample != null) ? TimedTextPacket.readText(sample, this.quickTime[i]) : "";
        }
        return complete;
    }

    int size() {
        return this.size;
    }

    /**
     * When a chapter starts in the video.
     */
    long getStart(int index) {
        return this.starts[index];
    }

    /**
     * When a chapter ends in the video, or {@link Chapter#UNKNOWN_END}.
     */
    long getEnd(int index) {
        return this.ends[index];
    }

    /**
     * Returns the name of a chapter. Empty if it has none or if it isn't downloaded yet.
     */
    @NotNull
    String getName(int index) {
        String name = this.names[index];
        return (name != null) ? name : "";
    }

    @Nullable
    String getLanguage() {
        return this.language;
    }

    /**
     * Returns the chapter whose start is the closest one to a time, or -1 if there is none.
     *
     * @param tolerance The largest difference that is allowed.
     */
    int find(long start, long tolerance) {
        int index = Arrays.binarySearch(this.starts, 0, this.size, start);
        if (index >= 0) return index;
        // The first chapter behind the time
        index = -index - 1;
        if (index == this.size || (index > 0 && start - this.starts[index - 1] <= this.starts[index] - start)) index--;
        return (index >= 0 && Math.abs(this.starts[index] - start) <= tolerance) ? index : -1;
    }

}
