package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.subtitle.tx3g.TextRegion;
import de.keksuccino.persephone.media.subtitle.tx3g.TimedTextSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds out what the renderers for subtitles need to know about a track.
 */
final class SubtitleSetup {

    /** Way more than the styles of real files need. */
    private static final int MAX_ENTRY_SIZE = 1024 * 1024;
    /** Every sample entry starts with 6 unused bytes and the number of the data reference. */
    private static final int COMMON_SIZE = 8;
    /** The highest bit of the display flags of Timed Text means that all subtitles of the track are forced. */
    private static final int DISPLAY_FLAGS = COMMON_SIZE;
    private static final byte[] BLOCK_SEPARATOR = {'\n', '\n'};

    private SubtitleSetup() {
    }

    /**
     * @param entryType Type of a sample entry in a subtitle track.
     * @return NULL if the format isn't supported.
     */
    @Nullable
    static SubtitleFormat getFormat(int entryType) {
        return switch (entryType) {
            case BoxTypes.TX3G, BoxTypes.TEXT -> SubtitleFormat.TX3G;
            case BoxTypes.WVTT -> SubtitleFormat.WEBVTT;
            default -> null;
        };
    }

    /**
     * Reads what the packets need from the sample entry that the reader is at: the whole content for Timed Text, and the header of the text file for WebVTT (ISO/IEC 14496-30).
     *
     * @return Empty if there is nothing or if it's broken.
     */
    static byte @NotNull [] read(@NotNull BoxReader reader) throws IOException {
        if (reader.getType() != BoxTypes.WVTT) return reader.readContent(MAX_ENTRY_SIZE);
        long end = reader.getDataEnd();
        for (long child = reader.getDataPosition() + COMMON_SIZE; reader.readChild(child, end); child = reader.getDataEnd()) {
            if (reader.getType() == BoxTypes.VTTC_HEADER) return reader.readContent(MAX_ENTRY_SIZE);
        }
        return CodecSetup.NONE;
    }

    /**
     * If a sample entry of Timed Text says that all subtitles are forced (QuickTime File Format, subtitle sample description).
     *
     * @param entry See {@link #read(BoxReader)}.
     */
    static boolean isForced(int entryType, byte @NotNull [] entry) {
        return entryType == BoxTypes.TX3G && entry.length > DISPLAY_FLAGS && entry[DISPLAY_FLAGS] < 0;
    }

    /**
     * Makes {@link de.keksuccino.persephone.media.video.container.SubtitleTrackInfo#codecPrivate()} for a track.
     *
     * @param track Has a supported format.
     * @param video The track with the picture that the subtitles belong to.
     */
    static byte @NotNull [] create(@NotNull TrackBox track, @NotNull TrackBox video) {
        List<SampleDescription> descriptions = track.getDescriptions();
        if (track.getDescription().getSubtitleFormat() == SubtitleFormat.WEBVTT) return joinHeaders(descriptions);
        List<TimedTextSetup.Entry> entries = new ArrayList<>(descriptions.size());
        for (SampleDescription description : descriptions) entries.add(new TimedTextSetup.Entry(description.getEntryType() == BoxTypes.TEXT, description.getCodecPrivate()));
        return new TimedTextSetup(createRegion(track, video), track.getTimeScale(), entries).toBytes();
    }

    /**
     * Every sample entry of a WebVTT track can have a header of its own, but a renderer only gets one for all cues. The styles and regions of all of them together do the same, except for the rare
     * case that two headers have different ones with the same name.
     */
    private static byte[] joinHeaders(List<SampleDescription> descriptions) {
        byte[] first = descriptions.get(0).getCodecPrivate();
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        joined.writeBytes(first);
        for (int i = 1; i < descriptions.size(); i++) {
            byte[] header = descriptions.get(i).getCodecPrivate();
            if (Arrays.equals(header, first)) continue;
            // The first line only says that it's WebVTT
            int start = 0;
            while (start < header.length && header[start] != '\n' && header[start] != '\r') start++;
            joined.writeBytes(BLOCK_SEPARATOR);
            joined.write(header, start, header.length - start);
        }
        return joined.toByteArray();
    }

    /**
     * Both tracks have a place on the same imaginary canvas (section 8.3.2). What counts is where the text is compared to the video.
     */
    private static TextRegion createRegion(TrackBox text, TrackBox video) {
        TrackBox.Placement textPlace = text.getPlacement();
        TrackBox.Placement videoPlace = video.getPlacement();
        double videoWidth = videoPlace.width() * videoPlace.scaleX();
        double videoHeight = videoPlace.height() * videoPlace.scaleY();
        if (videoWidth <= 0 || videoHeight <= 0) {
            videoWidth = video.getDisplayWidth();
            videoHeight = video.getDescription().getHeight();
        }
        return new TextRegion(textPlace.x() - videoPlace.x(), textPlace.y() - videoPlace.y(), textPlace.scaleX(), textPlace.scaleY(), textPlace.width(), textPlace.height(), videoWidth, videoHeight);
    }

}
