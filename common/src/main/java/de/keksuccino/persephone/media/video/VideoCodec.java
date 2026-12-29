package de.keksuccino.persephone.media.video;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The supported codecs for the pictures of a video.
 */
public enum VideoCodec {

    AV1("AV1"),
    VP9("VP9"),
    VP8("VP8");

    @NotNull
    private final String displayName;

    VideoCodec(@NotNull String displayName) {
        this.displayName = displayName;
    }

    /**
     * The name like people know it.
     */
    @NotNull
    public String getDisplayName() {
        return this.displayName;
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
