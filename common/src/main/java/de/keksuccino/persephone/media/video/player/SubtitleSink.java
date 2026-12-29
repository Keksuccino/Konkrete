package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Where finished subtitles go, normally a texture. Only the thread that draws the subtitles calls it.
 */
interface SubtitleSink {

    /**
     * Shows the update as soon as its moment is there. All updates get applied in the order in which they come in, also the ones that are too late, because every one builds on the ones before.<br>
     * Every moment that got drawn has an update, even if nothing changes, because the moments don't always come in the order of their time: a picture that is late can be older than the moment before it.
     *
     * @param images The ones that the update got created with. Their pixels get copied before this returns.
     * @return False if there is no memory for the pixels at the moment. It's enough to try it again in the next frame then.
     */
    boolean stage(@NotNull SubtitleMoment moment, @NotNull SubtitleUpdate update, @NotNull List<SubtitleImage> images);

    /**
     * Throws everything away, also what didn't get shown yet, and frees its memory. The next update has to be a complete one.
     */
    void clear();

}
