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
     * Has to get called for every moment that got drawn, even if the update is empty. A late picture can come after the updates for a later picture are in the queue already. It needs them too, but
     * they only get applied in time if there is an update for the late picture behind them.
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
