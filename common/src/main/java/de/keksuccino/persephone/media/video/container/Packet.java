package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;

/**
 * One encoded video frame, a small piece of encoded audio, or the subtitles for a moment. The data belongs to the packet, nobody changes it later. Only packets that are stored together in the file
 * share one array.
 *
 * @param timestampNanos When the packet gets shown or played. Can be negative at the start of the audio, see {@link AudioTrackInfo#codecDelayNanos()}.
 * @param durationNanos How long the picture or the subtitles are visible. 0 if the file doesn't tell it, which is normal for video. For audio, it's the length of all samples that the decoder
 * gives, including what has to get cut off, and only 0 if it can't be known.
 * @param discardPaddingNanos How much of the decoded audio has to get cut off at the end of the packet, or at its start if it's negative.
 * @param keyFrame If decoding can start at this packet.
 */
public record Packet(@NotNull TrackType track, long timestampNanos, long durationNanos, long discardPaddingNanos, boolean keyFrame, byte @NotNull [] data, int offset, int size) {

    public boolean isVideo() {
        return this.track == TrackType.VIDEO;
    }

}
