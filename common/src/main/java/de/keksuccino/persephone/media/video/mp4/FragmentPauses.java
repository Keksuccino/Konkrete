package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.container.AudioPause;
import de.keksuccino.persephone.media.video.container.Packet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Finds the pauses of an audio track in a file with movie fragments, see {@link AudioPause}. The tables of other files tell where the next sample is, but here, a reader has to go through all fragments
 * that have nothing of its track. The video in them tells how far they are.<br><br>
 *
 * Some files store all of their audio behind the video. Until the first sample came, that looks exactly like audio that starts late. And in old files whose fragments don't tell their time, audio
 * always seems to go on right behind the last sample, no matter how long the pause was. So a pause only counts in both cases if the rest isn't downloaded yet.
 */
final class FragmentPauses {

    private final BoxReader reader;
    private final FragmentFinder finder;
    private final MediaTrack audio;
    private final MediaTrack video;
    private final FragmentReader fragment;
    private final AudioPause pause = new AudioPause();
    /** Only for old files whose fragments don't tell their time. It's too low after going to another position, which only means that pauses get found later. */
    private long nextTime;
    /** If there was a sample of the audio since the last move. */
    private boolean sampleFound;

    FragmentPauses(@NotNull BoxReader reader, @NotNull Movie movie, @NotNull FragmentFinder finder, @NotNull MediaTrack audio, @NotNull MediaTrack video) {
        this.reader = reader;
        this.finder = finder;
        this.audio = audio;
        this.video = video;
        this.fragment = new FragmentReader(reader, movie, video.getBox().getNumber());
    }

    /**
     * Has to be called before the samples continue at another position.
     */
    void moveTo() {
        this.pause.reset();
        this.nextTime = 0;
        this.sampleFound = false;
    }

    /**
     * Has to be called for every sample of the audio.
     *
     * @param end When it ends, in ticks of its track.
     */
    void addSample(long end) {
        this.pause.addAudio(getPlayTime(this.audio, end));
        this.sampleFound = true;
    }

    /**
     * Has to be called for every fragment without a sample of the audio. If it fails, it can get called again for the same one.
     *
     * @param fragment Position of the movie fragment in the file.
     * @return NULL if it isn't clear yet that there is a pause.
     */
    @Nullable
    Packet addFragment(long fragment) throws IOException {
        this.fragment.open(fragment, this.nextTime);
        if (!this.fragment.next()) return null;
        long time = this.fragment.getTime();
        // Goes to the end of the fragment, because that's where the next one starts if it doesn't tell its time
        do {
            this.fragment.skipConstantRun();
        } while (this.fragment.next());
        // Has to be first, because it can fail
        boolean certain = this.sampleFound && this.finder.readTime(fragment) != FragmentFinder.NOT_FOUND;
        boolean counts = certain || this.isLastDownloaded(this.fragment.getEnd());
        this.nextTime = this.fragment.getNextTime();
        Packet packet = this.pause.addVideo(getPlayTime(this.video, time));
        return counts ? packet : null;
    }

    private static long getPlayTime(MediaTrack track, long ticks) {
        return track.getEdits().toPlayTime(track.toNanos(ticks));
    }

    /**
     * If looking for the next fragment would have to wait for the download.
     */
    private boolean isLastDownloaded(long position) throws IOException {
        long downloaded = this.reader.getAvailableEnd(position);
        return downloaded < this.reader.getEnd() && this.finder.findNext(position, downloaded) == FragmentFinder.NOT_FOUND;
    }

}
