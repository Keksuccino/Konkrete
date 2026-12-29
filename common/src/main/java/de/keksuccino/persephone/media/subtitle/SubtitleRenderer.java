package de.keksuccino.persephone.media.subtitle;

import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.util.List;

/**
 * Draws the subtitles of one track in pure Java. All times are nanoseconds in the time of the video. Only used by one thread at a time.<br><br>
 *
 * The subtitles come from a file that got loaded completely, or packet by packet with {@link #add(byte[], int, int, long, long)} out of a video file.
 */
public interface SubtitleRenderer extends Closeable {

    /**
     * Adds a packet of a video file. The order doesn't matter, and adding the same packet again, for example after a seek, does nothing.
     *
     * @param duration 0 if it's unknown.
     */
    void add(byte @NotNull [] data, int offset, int size, long time, long duration);

    /**
     * Draws everything that is visible at a time. Times can go forward and back in any steps, but going forward is the fastest.
     *
     * @return No overlapping images. Everything that looks the same as in the last call for the same canvas is the same object again. The list and the images stay valid until the call after the next one, then
     * their memory gets used for new ones.
     */
    @NotNull
    List<SubtitleImage> render(long time, @NotNull SubtitleCanvas canvas);

    /**
     * Until when the result of {@link #render(long, SubtitleCanvas)} for this time stays the same, as far as that's easy to tell. Gives the time itself while something is animated, and {@link Long#MAX_VALUE} if nothing comes
     * anymore.
     */
    long getUnchangedUntil(long time);

    /**
     * Frees the memory of packets that aren't needed for this time or later. By default, everything stays, because text is tiny. Images aren't.
     *
     * @return If something from before the time can be missing from now on. Then its packets have to get added again before going back that far.
     */
    default boolean discardBefore(long time) {
        return false;
    }

    /**
     * Frees everything. The images of the last calls stay valid.
     */
    @Override
    void close();

}
