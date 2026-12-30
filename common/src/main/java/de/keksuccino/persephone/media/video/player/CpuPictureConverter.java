package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.color.PictureConverter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the pictures of a video into RGBA pixels without the GPU. That's only for computers whose GPU can't do it, see {@link UploadRecovery}. It takes much more time, but the video still plays, with the same colors.
 */
final class CpuPictureConverter {

    @Nullable
    private PictureConverter converter;
    private int[] pixels = new int[0];

    /**
     * Converts a picture and copies the result into a buffer, which has to be mapped. Works on any thread.
     */
    synchronized void write(@NotNull DecodedPicture picture, @NotNull VideoStagingBuffer buffer) {
        if ((this.converter == null) || !this.converter.fits(picture)) this.converter = new PictureConverter(picture);
        int count = picture.width * picture.height;
        if (this.pixels.length < count) this.pixels = new int[count];
        int[] pixels = this.pixels;
        this.converter.convert(picture, pixels);
        // Java images have red and blue the other way around
        for (int i = 0; i < count; i++) {
            int pixel = pixels[i];
            pixels[i] = (pixel & 0xFF00FF00) | ((pixel >> 16) & 0xFF) | ((pixel & 0xFF) << 16);
        }
        buffer.writeConverted(picture, pixels);
    }

}
