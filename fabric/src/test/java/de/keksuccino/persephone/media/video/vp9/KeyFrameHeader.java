package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import org.jetbrains.annotations.NotNull;

/**
 * Writes the uncompressed header of a key frame (section 6.2 of the specification), followed by a compressed header with a single byte. The default is a valid one with 16x16 pixels.
 */
public final class KeyFrameHeader {

    public static final int BT_709 = 2;
    public static final int RGB = 7;

    private int profile;
    private PixelFormat format = PixelFormat.YUV_420_8;
    private int colorSpace = BT_709;
    private boolean reserved;
    private int width = 16;

    /**
     * Sets the pixel format, together with the only profile that can have it.
     */
    @NotNull
    public KeyFrameHeader format(@NotNull PixelFormat format) {
        this.format = format;
        return this.profile(((format.bitDepth() > 8) ? 2 : 0) | (((format.chromaShiftX() & format.chromaShiftY()) != 0) ? 0 : 1));
    }

    @NotNull
    public KeyFrameHeader profile(int profile) {
        this.profile = profile;
        return this;
    }

    @NotNull
    public KeyFrameHeader colorSpace(int colorSpace) {
        this.colorSpace = colorSpace;
        return this;
    }

    /**
     * Sets the bit behind the pixel format, which has to be 0. Only the profiles 1 and 3 have it.
     */
    @NotNull
    public KeyFrameHeader reserved() {
        this.reserved = true;
        return this;
    }

    @NotNull
    public KeyFrameHeader width(int width) {
        this.width = width;
        return this;
    }

    public byte @NotNull [] toBytes() {
        BitWriter header = new BitWriter().write(2, 2).write(this.profile & 1, 1).write(this.profile >> 1, 1);
        if (this.profile == 3) header.write(false);
        // No show_existing_frame, key frame, shown, not error resilient, and the sync code
        header.write(0b0010, 4).write(0x498342, 24);
        if (this.profile >= 2) header.write(this.format.bitDepth() == 12);
        header.write(this.colorSpace, 3);
        // Limited range
        if (this.colorSpace != RGB) header.write(false);
        if ((this.profile & 1) != 0) {
            if (this.colorSpace != RGB) header.write(this.format.chromaShiftX(), 1).write(this.format.chromaShiftY(), 1);
            header.write(this.reserved);
        }
        header.write(this.width - 1, 16).write(15, 16);
        // No other render size, refresh_frame_context, frame_parallel_decoding_mode, frame_context_idx, loop filter, quantizers, segmentation and tiles: all of them are 0
        header.write(0, 1 + 1 + 1 + 2 + (6 + 3 + 1) + (8 + 3) + 1 + 1);
        // The size of the compressed header
        return header.write(1, 16).write(0, 7).write(0, 8).toBytes();
    }

}
