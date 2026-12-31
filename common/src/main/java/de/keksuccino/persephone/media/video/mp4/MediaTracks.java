package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.AudioFormat;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackList;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.opus.OpusPackets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Describes the tracks of a movie for everybody outside of this package, and prepares them for getting played.
 */
final class MediaTracks {

    private static final int MIN_START_FRAGMENTS = 2;
    /** The first ones can be broken, for example in recordings. */
    private static final int MAX_CHECKED_SAMPLES = 8;
    /** Enough to find out about the frame rate. The list with the durations of that many samples always fits into a single block of its {@link Table}. */
    private static final int MAX_MEASURED_SAMPLES = 2000;
    /** The first frames are often a bit longer or shorter than the others, so a few more are needed. */
    private static final int MIN_MEASURED_SAMPLES = 10;
    /** Some files have a movie fragment for every single frame, and all tracks take turns. */
    private static final int MAX_MEASURED_FRAGMENTS = 32;

    private final BoxReader reader;
    private final Movie movie;
    /** NULL if the file has no movie fragments. */
    @Nullable
    private final FragmentFinder fragments;
    /** The description of every track of the movie. */
    private final List<TrackInfo> infos = new ArrayList<>();
    private final TrackList list;
    private final long startOffset;

    /**
     * @throws VideoFormatException If there is no video track that can get played.
     */
    MediaTracks(@NotNull BoxReader reader, @NotNull Movie movie, @Nullable FragmentFinder fragments) throws IOException {
        this.reader = reader;
        this.movie = movie;
        this.fragments = fragments;
        List<VideoTrackInfo> video = new ArrayList<>();
        List<AudioTrackInfo> audio = new ArrayList<>();
        List<SubtitleTrackInfo> subtitles = new ArrayList<>();
        for (TrackBox box : movie.getTracks()) {
            this.readAudioFormat(box);
            TrackInfo info = box.toTrackInfo();
            this.infos.add(info);
            if (!info.isPlayable()) continue;
            switch (info.type()) {
                case VIDEO -> video.add(this.createVideoInfo(info, box));
                case AUDIO -> audio.add(createAudioInfo(info, box));
                case SUBTITLES -> subtitles.add(this.createSubtitleInfo(info, box));
            }
        }
        this.list = new TrackList(this.infos, video, audio, subtitles);
        this.startOffset = this.findStartOffset();
    }

    private VideoTrackInfo createVideoInfo(TrackInfo info, TrackBox box) throws IOException {
        SampleDescription description = box.getDescription();
        return new VideoTrackInfo(info, description.getVideoCodec(), description.getCodecPrivate(), description.getWidth(), description.getHeight(), box.getDisplayWidth(), description.getHeight(), this.findFrameDuration(box), description.getColorInfo());
    }

    /**
     * For some codecs, the first samples of a track tell more about it than its sample entry, see {@link AudioFormat}. As long as they aren't downloaded, the entry has to be good enough.
     */
    private void readAudioFormat(TrackBox box) throws IOException {
        AudioSetup audio = box.getDescriptions().isEmpty() ? null : box.getDescription().getAudio();
        if (audio == null || !AudioFormat.isInPackets(audio.getCodec())) return;
        SampleTable samples = box.createSampleTable(this.reader);
        for (int i = 0; i < MAX_CHECKED_SAMPLES && samples.load(i); i++) {
            if (this.readAudioFormat(audio, samples.getPosition(), samples.getSize())) return;
        }
        if (samples.getCount() > 0 || this.fragments == null) return;
        FragmentReader fragment = new FragmentReader(this.reader, this.movie, box.getNumber());
        long position = this.movie.getFirstFragment();
        for (int i = Math.max(MIN_START_FRAGMENTS, this.movie.getTracks().size()); i > 0; i--) {
            position = this.fragments.findNext(position, this.reader.getAvailableEnd(position));
            if (position == FragmentFinder.NOT_FOUND) return;
            fragment.open(position, 0);
            for (int j = 0; j < MAX_CHECKED_SAMPLES && fragment.next(); j++) {
                if (this.readAudioFormat(audio, fragment.getPosition(), fragment.getSize())) return;
            }
            position = fragment.getEnd();
        }
    }

    /**
     * @return If there is no need to look at another sample.
     */
    private boolean readAudioFormat(AudioSetup audio, long position, long size) throws IOException {
        int length = AudioFormat.getNeededSize(audio.getCodec(), size);
        if (position > this.reader.getAvailableEnd(position) - length) return true;
        byte[] start = this.reader.readBytes(position, length);
        if (start == null) return true;
        int sampleSize = (int) Math.min(Integer.MAX_VALUE, size);
        String otherCodec = AudioFormat.findOtherCodec(audio.getCodec(), start, 0, sampleSize);
        if (otherCodec != null) {
            audio.setUnsupported(otherCodec);
            return true;
        }
        AudioFormat format = AudioFormat.read(audio.getCodec(), start, 0, sampleSize);
        if (format != null) audio.setFormat(format);
        return format != null;
    }

    private static AudioTrackInfo createAudioInfo(TrackInfo info, TrackBox box) {
        AudioSetup audio = box.getDescription().getAudio();
        return new AudioTrackInfo(info, audio.getCodec(), audio.getCodecPrivate(), audio.getSampleRate(), audio.getChannels(), getPreSkipNanos(audio), audio.getCodec().getPreRollNanos());
    }

    /**
     * Files with several video tracks are very rare, so it doesn't matter that the first one that can get played isn't always the one that gets played.
     */
    private SubtitleTrackInfo createSubtitleInfo(TrackInfo info, TrackBox box) {
        TrackBox video = box;
        for (TrackBox candidate : this.movie.getTracks()) {
            if (candidate.getType() == TrackType.VIDEO && candidate.toTrackInfo().isPlayable()) {
                video = candidate;
                break;
            }
        }
        return new SubtitleTrackInfo(info, box.getDescription().getSubtitleFormat(), SubtitleSetup.create(box, video));
    }

    /**
     * How much audio the encoder has added in front of the real one.
     */
    private static long getPreSkipNanos(@Nullable AudioSetup audio) {
        return (audio != null && audio.getCodec() == AudioCodec.OPUS) ? MediaTime.toNanos(OpusPackets.getPreSkip(audio.getCodecPrivate()), OpusPackets.SAMPLE_RATE) : 0;
    }

    /**
     * Returns the average duration of the first frames in nanoseconds, or 0 if the start of the file doesn't tell anything about it. The duration in the header of the track isn't used, because it's wrong
     * in some files.
     */
    private long findFrameDuration(TrackBox box) throws IOException {
        SampleTable samples = box.createSampleTable(this.reader);
        int count = Math.min(MAX_MEASURED_SAMPLES, samples.getCount());
        long duration = samples.getDecodingTime(count);
        if (this.fragments != null) {
            FragmentReader fragment = new FragmentReader(this.reader, this.movie, box.getNumber());
            long position = this.movie.getFirstFragment();
            for (int i = 0; i < MAX_MEASURED_FRAGMENTS && count < MIN_MEASURED_SAMPLES; i++) {
                // Nothing can get played before the first frame is downloaded, but it's not worth it to wait for more of them
                position = this.fragments.findNext(position, (count == 0) ? Long.MAX_VALUE : this.reader.getAvailableEnd(position));
                if (position == FragmentFinder.NOT_FOUND) break;
                fragment.open(position, 0);
                while (count < MAX_MEASURED_SAMPLES && fragment.next()) {
                    duration += fragment.getDuration();
                    count++;
                }
                position = fragment.getEnd();
            }
        }
        return (count == 0) ? 0 : MediaTime.toNanos(duration, box.getTimeScale()) / count;
    }

    /**
     * Not every file starts at 0, for example recordings of live streams. Returns when the first track starts in nanoseconds. If an edit list lets a track start with a pause, that's intended. Then
     * this returns 0, so the pause stays.
     */
    private long findStartOffset() throws IOException {
        long start = this.findStart(this.list.getDefaultVideo().track());
        // Nearly always, there is no need to look for the audio
        if (start > 0 && this.list.getDefaultAudio() != null) start = Math.min(start, this.findStart(this.list.getDefaultAudio().track()));
        return (start == Long.MAX_VALUE) ? 0 : Math.max(0, start);
    }

    /**
     * Returns when the first sample of a track gets shown in nanoseconds, or {@link Long#MAX_VALUE} if the start of the file doesn't tell it.
     */
    private long findStart(TrackInfo track) throws IOException {
        TrackBox box = this.findBox(track);
        EditList edits = box.readEditList(this.reader, this.movie.getTimeScale(), EditList.NO_END);
        if (edits != null && edits.hasDelay()) return 0;
        SampleTable samples = box.createSampleTable(this.reader);
        long time;
        if (samples.getCount() > 0) {
            time = (edits == null) ? samples.getTime(0) : 0;
        } else {
            if (this.fragments == null) return Long.MAX_VALUE;
            FragmentReader fragment = new FragmentReader(this.reader, this.movie, box.getNumber());
            long position = this.movie.getFirstFragment();
            boolean found = false;
            // Every track can have fragments of its own, so the first one doesn't have to know all tracks
            for (int i = Math.max(MIN_START_FRAGMENTS, this.movie.getTracks().size()); i > 0 && !found; i--) {
                position = this.fragments.findNext(position);
                if (position == FragmentFinder.NOT_FOUND) break;
                fragment.open(position, 0);
                found = fragment.next();
                position = fragment.getEnd();
            }
            if (!found) return Long.MAX_VALUE;
            // An edit list takes care of the difference between decoding and showing
            time = (edits == null) ? fragment.getTime() : fragment.getNextTime() - fragment.getDuration();
        }
        return MediaTime.toNanos(time, box.getTimeScale());
    }

    private TrackBox findBox(TrackInfo track) {
        return this.movie.getTracks().get(this.infos.indexOf(track));
    }

    @NotNull
    TrackList getList() {
        return this.list;
    }

    /**
     * By how much all tracks get moved, so the video starts at 0. In nanoseconds.
     */
    long getStartOffset() {
        return this.startOffset;
    }

    /**
     * Prepares a track for reading its samples. The times of its edit list already start at 0, so nobody has to subtract {@link #getStartOffset()} from them.<br>
     * Every reader should have a {@link MediaTrack} of its own. The tables in it remember the place that got used last, so sharing one between readers at different positions would be slow.
     *
     * @param info A track from the {@link #getList()} without a problem.
     */
    @NotNull
    MediaTrack create(@NotNull TrackInfo info) throws IOException {
        TrackBox box = this.findBox(info);
        SampleTable samples = box.createSampleTable(this.reader);
        long end = EditList.NO_END;
        if (this.fragments == null) end = MediaTime.toNanos((box.getDuration() > 0) ? box.getDuration() : samples.findEnd(), box.getTimeScale());
        EditList edits = box.readEditList(this.reader, this.movie.getTimeScale(), end);
        // Without an edit list, only the codec knows which part of the audio isn't real
        if (edits == null) edits = EditList.startingAt(getPreSkipNanos(box.getDescription().getAudio()));
        return new MediaTrack(this.reader, box, info.type(), samples, edits.movedBy(this.startOffset));
    }

}
