package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.AudioCodec;
import org.jetbrains.annotations.NotNull;

/**
 * An audio track. The headers of the codec are what counts when they say something else.
 *
 * @param codecPrivate Setup data of the codec, empty if there is none. It always has the format that Matroska files use, no matter which container it comes from: the three header packets with Xiph lacing
 * for Vorbis and the identification header ("OpusHead") for Opus.
 * @param codecDelayNanos How much audio at the start of the track has to get thrown away. The timestamps of the packets already include it, so that audio has negative
 * timestamps if the track starts together with the video.
 * @param seekPreRollNanos How much audio has to get decoded before the target of a seek until the sound is right.
 */
public record AudioTrackInfo(@NotNull TrackInfo track, @NotNull AudioCodec codec, byte @NotNull [] codecPrivate, double sampleRate, int channels, long codecDelayNanos, long seekPreRollNanos) {
}
