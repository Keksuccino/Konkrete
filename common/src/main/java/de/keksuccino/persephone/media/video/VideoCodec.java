package de.keksuccino.persephone.media.video;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The supported codecs for the pictures of a video.
 */
public enum VideoCodec {

    AV1("V_AV1"),
    VP9("V_VP9"),
    VP8("V_VP8");

    /** The name of the codec in WebM and Matroska files. */
    @NotNull
    private final String codecId;

    VideoCodec(@NotNull String codecId) {
        this.codecId = codecId;
    }

    /**
     * @return NULL if the codec isn't supported.
     */
    @Nullable
    public static VideoCodec ofId(@NotNull String codecId) {
        for (VideoCodec codec : values()) {
            if (codec.codecId.equals(codecId)) return codec;
        }
        return null;
    }

    @NotNull
    public String getId() {
        return this.codecId;
    }

    /**
     * If files can have packets that {@link #isHidden(byte, byte)} is true for.
     */
    @ApiStatus.Internal
    public boolean hasHiddenPackets() {
        return this != AV1;
    }

    /**
     * If a packet only has frames that never get shown, because they are only there as references for later ones. VP8 stores such frames as packets of their own, the other codecs
     * normally put them into the packet of the next visible frame.
     *
     * @param firstByte The first byte of the packet.
     * @param lastByte The last one, which is the same if there is only one.
     */
    @ApiStatus.Internal
    public boolean isHidden(byte firstByte, byte lastByte) {
        return switch (this) {
            case AV1 -> false;
            // The bits show_existing_frame and show_frame, which are at the same place for all profiles with 8 bits. A packet with several frames has an index at its end.
            case VP9 -> ((firstByte & 0xD0) == 0x80) && ((firstByte & 0x0A) == 0) && ((lastByte & 0xE0) != 0xC0);
            // The bit show_frame
            case VP8 -> (firstByte & 0x10) == 0;
        };
    }

}
