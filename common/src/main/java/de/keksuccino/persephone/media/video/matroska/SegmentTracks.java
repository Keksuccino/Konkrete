package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.AudioFormat;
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

    /** How far to go into the file for the first packets of all tracks. They normally are in its first second. */
    private static final int MAX_SEARCH_SIZE = 16 * 1024 * 1024;

    private final List<TrackEntry> entries;
    private TrackList list;

    /**
     * Reads the Tracks element that the reader is at.
     *
     * @throws VideoFormatException If there is no video track that can get played.
     */
    SegmentTracks(@NotNull EbmlReader reader) throws IOException {
        this.entries = TrackEntry.readAll(reader);
        this.list = this.createList();
    }

    private TrackList createList() throws VideoFormatException {
        List<TrackInfo> all = new ArrayList<>();
        List<VideoTrackInfo> video = new ArrayList<>();
        List<AudioTrackInfo> audio = new ArrayList<>();
        List<SubtitleTrackInfo> subtitles = new ArrayList<>();
        for (TrackEntry entry : this.entries) {
            TrackInfo info = entry.getInfo();
            all.add(info);
            if (!info.isPlayable()) continue;
            switch (info.type()) {
                case VIDEO -> video.add(entry.toVideoTrack());
                case AUDIO -> audio.add(entry.toAudioTrack());
                case SUBTITLES -> subtitles.add(entry.toSubtitleTrack());
            }
        }
        return new TrackList(all, video, audio, subtitles);
    }

    /**
     * Some audio tracks can have a wrong sample rate and number of channels in their header, see {@link AudioFormat}. This replaces them with the ones of their first packet. If that isn't downloaded yet
     * or too far away, the header has to be good enough.
     */
    void readAudioFormats(@NotNull EbmlReader reader, @NotNull ClusterFinder clusters, long firstCluster) throws IOException {
        List<TrackEntry> missing = new ArrayList<>();
        for (AudioTrackInfo track : this.list.getAudio()) {
            if (AudioFormat.isInPackets(track.codec())) missing.add(this.getEntry(track.track()));
        }
        long availableEnd = reader.getAvailableEnd(firstCluster);
        // Behind the end of the file, there is nothing to wait for
        if (availableEnd >= reader.getEnd()) availableEnd = Long.MAX_VALUE;
        if (missing.isEmpty() || firstCluster > availableEnd - BlockReader.MAX_HEADERS_SIZE) return;
        long end = Math.min(firstCluster + MAX_SEARCH_SIZE, availableEnd);
        // Without the blocks of the video, looking for a track without any packets would go through the whole file
        List<TrackEntry> tracks = new ArrayList<>(missing);
        tracks.add(this.getEntry(this.list.getDefaultVideo().track()));
        BlockReader blocks = new BlockReader(reader, clusters, tracks.toArray(TrackEntry[]::new));
        blocks.moveTo(firstCluster);
        // The next block has to be there too. Otherwise, going on would wait for it
        while (!missing.isEmpty() && blocks.next() && blocks.getDataEnd() + BlockReader.MAX_HEADERS_SIZE <= end) {
            if (!missing.contains(blocks.getTrack())) continue;
            TrackEntry track = blocks.getTrack();
            byte[] frame = blocks.readFirstFrame();
            if (frame == null) continue;
            String otherCodec = AudioFormat.findOtherCodec(track.getAudioCodec(), frame, 0, frame.length);
            AudioFormat format = AudioFormat.read(track.getAudioCodec(), frame, 0, frame.length);
            if (otherCodec != null) {
                track.setUnsupported(otherCodec);
            } else if (format != null) {
                track.setAudioFormat(format);
            } else {
                continue;
            }
            missing.remove(track);
        }
        this.list = this.createList();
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
