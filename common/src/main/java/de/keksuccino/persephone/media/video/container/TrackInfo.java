package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Set;

/**
 * One track of a video file, with everything that helps to choose one. Two demuxers for the same file give equal objects for tracks that can get played.
 *
 * @param number Identifies the track inside of its file.
 * @param codecName Name of the codec like people know it, also for the ones that aren't supported.
 * @param language Language tag (BCP 47) like "de", "ja" or "pt-BR". NULL if the file doesn't tell it.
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
