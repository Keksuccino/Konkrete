package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackList;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * All video, audio and subtitle tracks of a segment.
 */
final class SegmentTracks {

    private final List<TrackEntry> entries;
    private final TrackList list;

    /**
     * Reads the Tracks element that the reader is at.
     *
     * @throws VideoFormatException If there is no video track that can get played.
     */
    SegmentTracks(@NotNull EbmlReader reader) throws IOException {
        this.entries = TrackEntry.readAll(reader);
        List<TrackInfo> all = new ArrayList<>();
        List<VideoTrackInfo> video = new ArrayList<>();
        List<AudioTrackInfo> audio = new ArrayList<>();
        List<SubtitleTrackInfo> subtitles = new ArrayList<>();
        for (TrackEntry entry : this.entries) {
            TrackInfo info = entry.getInfo();
            all.add(info);
            if (!info.isPlayable()) continue;
            switch (info.type()) {
                case VIDEO -> video.add(entry.toVideoTrack(reader));
                case AUDIO -> audio.add(entry.toAudioTrack(reader));
                case SUBTITLES -> subtitles.add(entry.toSubtitleTrack(reader));
            }
        }
        this.list = new TrackList(all, video, audio, subtitles);
    }

    @NotNull
    TrackList getList() {
        return this.list;
    }

    @NotNull
    TrackEntry getEntry(@NotNull TrackInfo track) {
        for (TrackEntry entry : this.entries) {
            if (entry.getInfo().equals(track)) return entry;
        }
        throw new IllegalArgumentException("Track " + track.number() + " doesn't exist");
    }

}
