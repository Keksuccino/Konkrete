package de.keksuccino.persephone.media.subtitle.tx3g;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * Where a text track is in the picture (3GPP TS 26.245, section 5.7). The track is a rectangle that the header of the video file places somewhere on the video or next to it, and all positions inside
 * of the track are relative to its top left corner. Everything here comes from the file as it is, so sizes can be 0, which is what many programs write.
 *
 * @param x Left edge of the track in units of the video. 0 is the left edge of the video.
 * @param y Top edge of the track in units of the video.
 * @param scaleX How many units of the video one unit of the track is wide. Always greater than 0.
 * @param scaleY How many units of the video one unit of the track is high. Always greater than 0.
 * @param width Width of the track in its own units.
 * @param height Height of the track in its own units.
 * @param videoWidth Width of the video in its units, normally the size that the file wants it to be shown with.
 */
public record TextRegion(double x, double y, double scaleX, double scaleY, double width, double height, double videoWidth, double videoHeight) {

    static final int SIZE = 8 * Double.BYTES;

    void write(@NotNull ByteBuffer target) {
        target.putDouble(this.x).putDouble(this.y).putDouble(this.scaleX).putDouble(this.scaleY).putDouble(this.width).putDouble(this.height).putDouble(this.videoWidth).putDouble(this.videoHeight);
    }

    @NotNull
    static TextRegion read(@NotNull ByteBuffer source) {
        return new TextRegion(source.getDouble(), source.getDouble(), source.getDouble(), source.getDouble(), source.getDouble(), source.getDouble(), source.getDouble(), source.getDouble());
    }

}
