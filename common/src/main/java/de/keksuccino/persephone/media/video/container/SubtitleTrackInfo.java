package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import org.jetbrains.annotations.NotNull;

/**
 * A subtitle track.
 *
 * @param codecPrivate What all packets of the track need, empty if there is nothing. For ASS, it's the start of the script with its styles, everything up to the events. The other formats don't need it.
 */
public record SubtitleTrackInfo(@NotNull TrackInfo track, @NotNull SubtitleFormat format, byte @NotNull [] codecPrivate) {
}
