package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import org.jetbrains.annotations.NotNull;

/**
 * What a file says about a subtitle track. {@link de.keksuccino.persephone.media.subtitle.SubtitleRenderers#create} turns it into a renderer, which then needs the packets of the track to draw the
 * subtitles.<br>
 * To find the same track again, always compare {@link #track()}. The objects of this class normally aren't equal for two demuxers, not even for the same file, because of the array in them.
 *
 * @param codecPrivate What all packets of the track need, empty if there is nothing. For ASS, it's the start of the script with its styles, everything up to the events. For WebVTT, it's the start of
 * the file with its styles and regions, everything up to the first cue. For Timed Text, it's a {@link de.keksuccino.persephone.media.subtitle.tx3g.TimedTextSetup}. The other formats don't need it.
 * Don't change the array.
 */
public record SubtitleTrackInfo(@NotNull TrackInfo track, @NotNull SubtitleFormat format, byte @NotNull [] codecPrivate) {
}
