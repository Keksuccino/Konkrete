package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.AudioCodec;
import org.jetbrains.annotations.NotNull;

/**
 * What a file says about an audio track. {@link de.keksuccino.persephone.media.video.AudioDecoders#create(AudioTrackInfo)} creates the decoder for it.<br>
 * To find the same track again, always compare {@link #track()}. The objects of this class normally aren't equal for two demuxers, not even for the same file, because of the array in them.
 *
 * @param codecPrivate Setup data of the codec, empty if there is none. It always has the format that Matroska files use, no matter which container it comes from: the three header packets with Xiph lacing
 * for Vorbis and the identification header ("OpusHead") for Opus. Don't change the array, because the decoders get created with it.
 * @param sampleRate Samples per second. Only good as information, because the value can be wrong, and Opus always gets decoded with 48000. For playing, use
 * {@link de.keksuccino.persephone.media.video.audio.AudioDecoder#getSampleRate()}.
 * @param channels Number of channels. For playing, use {@link de.keksuccino.persephone.media.video.audio.AudioDecoder#getChannels()}.
 * @param codecDelayNanos How much audio the encoder added at the start of the track. Only good as information, nobody has to cut it off: the timestamps of the packets already include it, so it's in
 * front of the time 0 if the track starts together with the video, and nothing in front of 0 may get played.
 * @param seekPreRollNanos How much audio has to get decoded before the target of a seek until the sound is right. Only good as information, because {@link Demuxer#seek(long)} already starts early
 * enough.
 */
public record AudioTrackInfo(@NotNull TrackInfo track, @NotNull AudioCodec codec, byte @NotNull [] codecPrivate, double sampleRate, int channels, long codecDelayNanos, long seekPreRollNanos) {
}
