package de.keksuccino.persephone.media.subtitle;

import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.util.List;

/**
 * Draws the subtitles of one file or one track into images in the memory, without the GPU and without anything of the game. {@link SubtitleRenderers} creates it. Showing the images is up to the
 * caller, for example by uploading them into a texture.<br><br>
 *
 * Keep one renderer as long as the subtitles are needed, and call {@link #render(long, SubtitleCanvas)} for every new time. All times are nanoseconds in the time of the video.
 * <ul>
 *     <li><b>Only one thread at a time can use a renderer</b>, because nothing in it is synchronized. It can be any thread, but a background thread is best: {@code render} has to wait for the drive
 *     if a text needs a new font, or if the images come from a PGS file. The first font that didn't come with the video can even take a few seconds, because the names of all installed fonts get read
 *     for it.</li>
 *     <li>Always {@link #close()} it. A PGS file stays open until then.</li>
 * </ul>
 *
 * A renderer for a file has all of its subtitles from the start. A renderer for a track inside of a video file gets them packet by packet with {@link #add(byte[], int, int, long, long)}.
 */
public interface SubtitleRenderer extends Closeable {

    /**
     * Adds a packet of a subtitle track, which normally has one subtitle in it. Only needed for renderers from {@link SubtitleRenderers#create}, the ones for files have everything already.<br><br>
     *
     * The order doesn't matter, and adding the same packet again, for example after a seek, does nothing. The last result of {@link #getUnchangedUntil(long)} doesn't count anymore after this, because
     * the new subtitle can start earlier.
     *
     * @param data Contains the packet exactly like {@link de.keksuccino.persephone.media.video.container.Demuxer#readPacket()} returns it. It gets copied, so the array can be reused.
     * @param time When the subtitle appears, in nanoseconds.
     * @param duration In nanoseconds. 0 if it's unknown, then the subtitle stays until the next one starts.
     */
    void add(byte @NotNull [] data, int offset, int size, long time, long duration);

    /**
     * Draws everything that is visible at a time. Times can go forward and back in any steps, but going forward is the fastest. {@link #getUnchangedUntil(long)} tells how long the result stays the
     * same, so there is no need to call this for every frame.
     *
     * @param time In nanoseconds.
     * @param canvas Has to stay the same as long as possible, because everything gets drawn again for another one.
     * @return No overlapping images. Empty if nothing is visible. Everything that looks the same as in the last call for the same canvas is the same object again, so only the new objects have to get
     * uploaded. Compare them with {@code ==}, because {@code equals} doesn't look at the pixels. The images stay valid until the call after the next one, then their memory gets used for new ones.
     * Whoever needs the pixels longer has to copy or upload them before.
     */
    @NotNull
    List<SubtitleImage> render(long time, @NotNull SubtitleCanvas canvas);

    /**
     * Tells how long the result of {@link #render(long, SubtitleCanvas)} stays the same for the same canvas, so all calls of it between the given time and the result can be skipped.<br><br>
     *
     * The result can be too early, but never too late, unless {@link #add(byte[], int, int, long, long)} gets called. Ask again after that. It's the most exact right after {@code render} for the same
     * time.
     *
     * @param time In nanoseconds.
     * @return In nanoseconds. The given time itself while something is animated, because every frame can look different then. {@link Long#MAX_VALUE} if nothing changes anymore.
     */
    long getUnchangedUntil(long time);

    /**
     * Frees the memory of packets that are only needed before a time. Call it now and then while a long video plays, because the images of a PGS track would fill the memory otherwise. The renderers
     * for ASS and SRT always keep everything, because text is tiny.
     *
     * @param time In nanoseconds. Best a bit behind the current position, so jumping back a little doesn't need the packets again.
     * @return If something from before the time can be missing from now on. Then its packets have to get added again before going back that far.
     */
    default boolean discardBefore(long time) {
        return false;
    }

    /**
     * Frees everything, and closes the file of the subtitles if it's still open. The images of the last calls stay valid.
     */
    @Override
    void close();

}
