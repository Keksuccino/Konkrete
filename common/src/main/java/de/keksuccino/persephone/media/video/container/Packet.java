package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;

/**
 * One encoded video frame, a small piece of encoded audio, or the subtitles for a moment. {@link Demuxer#readPacket()} reads them out of a video file, and
 * {@link de.keksuccino.persephone.media.video.decoder.VideoDecoder}, {@link de.keksuccino.persephone.media.video.audio.AudioDecoder} and
 * {@link de.keksuccino.persephone.media.subtitle.SubtitleRenderer} decode them.<br>
 * A few packets of VP8 and VP9 videos have no picture, because only later frames need them. They have to get decoded like all others, but the decoder gives no picture for them, and their timestamp
 * has no meaning.<br>
 * Audio packets with a size of 0 have no sound either. They mean that the file has none between the audio packet before them and their time, see {@link Demuxer#readPacket()}.
 *
 * @param timestampNanos When the packet gets shown or played. Negative for everything in front of the start of the video, like the frames before the start of a cut video, or what the encoder added at
 * the start of the audio. These packets have to get decoded too, because later ones need them, but only what is still visible or audible from 0 on may get shown or played.
 * @param durationNanos How long the picture or the subtitles are visible. 0 if the file doesn't tell it, which is normal for video in MKV and WebM files. For audio, it's the length of all samples that
 * the decoder gives, including what has to get cut off, and only 0 if it can't be known. The first packet of a Vorbis track has a length too, although the decoder gives no samples for it.
 * @param discardPaddingNanos How much of the decoded audio has to get cut off at the end of the packet, or at its start if it's negative.
 * @param keyFrame If decoding can start at this packet.
 * @param data The array that contains the packet. It can be larger, because packets that are stored together in the file share one. Never change it, not even after decoding: other packets can be in
 * it, and video decoders still read from it later.
 * @param offset Where the packet starts in the array.
 * @param size Size of the packet in bytes.
 */
public record Packet(@NotNull TrackType track, long timestampNanos, long durationNanos, long discardPaddingNanos, boolean keyFrame, byte @NotNull [] data, int offset, int size) {

    public boolean isVideo() {
        return this.track == TrackType.VIDEO;
    }

}
