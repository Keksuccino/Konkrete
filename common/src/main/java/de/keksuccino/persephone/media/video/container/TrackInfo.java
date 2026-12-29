package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Set;

/**
 * One track of a video file, with everything that helps to choose one.<br>
 * Two demuxers for the same file give equal objects for tracks that can get played. So a track of one demuxer can also get passed to {@link Demuxer#selectTracks(TrackInfo...)} of another one, or get
 * compared to find the same track again. Tracks with a problem are never equal then.
 *
 * @param number Identifies the track inside of its file.
 * @param codecName Name of the codec like people know it, also for the ones that aren't supported.
 * @param language Language tag (BCP 47) like "de", "ja" or "pt-BR", made for {@link java.util.Locale#forLanguageTag(String)}. NULL if the file doesn't tell it. MKV and WebM files that don't tell it
 * count as "en" instead, because that's the default of the format. So English can also mean that nobody set the language.
 * @param name Title of the track, like "Director's commentary". NULL if it has none.
 * @param problem Why the track can't get played, NULL if it can.
 */
public record TrackInfo(long number, @NotNull TrackType type, @NotNull String codecName, @Nullable String language, @Nullable String name, @NotNull Set<TrackFlag> flags, @Nullable VideoFormatException problem) {

    public boolean has(@NotNull TrackFlag flag) {
        return this.flags.contains(flag);
    }

    public boolean isPlayable() {
        return this.problem == null;
    }

}
