package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.container.ColorInfo;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * What a track says about its pictures (RFC 9559, section 5.1.4.1.28).
 */
final class VideoSettings {

    private static final int MAX_SIZE = 65536;

    // DisplayUnit
    private static final int UNIT_PIXELS = 0;
    private static final int UNIT_ASPECT_RATIO = 3;

    /** 0 if the file has no usable value. */
    int width;
    /** 0 if the file has no usable value. */
    int height;
    @NotNull
    ColorInfo colorInfo = ColorInfo.UNKNOWN;
    /** How many pixels at the sides shouldn't get shown. */
    private int horizontalCrop;
    private int verticalCrop;
    private int displayWidth;
    private int displayHeight;
    private int displayUnit;

    /**
     * Reads the Video element that the reader is at.
     */
    void read(@NotNull EbmlReader reader) throws IOException {
        long end = reader.getDataEnd();
        long next;
        for (long child = reader.getDataPosition(); reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            switch (reader.getId()) {
                case ElementIds.PIXEL_WIDTH -> this.width = readSize(reader);
                case ElementIds.PIXEL_HEIGHT -> this.height = readSize(reader);
                case ElementIds.PIXEL_CROP_LEFT, ElementIds.PIXEL_CROP_RIGHT -> this.horizontalCrop += readSize(reader);
                case ElementIds.PIXEL_CROP_TOP, ElementIds.PIXEL_CROP_BOTTOM -> this.verticalCrop += readSize(reader);
                case ElementIds.DISPLAY_WIDTH -> this.displayWidth = readSize(reader);
                case ElementIds.DISPLAY_HEIGHT -> this.displayHeight = readSize(reader);
                case ElementIds.DISPLAY_UNIT -> this.displayUnit = (int) reader.readUnsigned(UNIT_PIXELS, 0, 255);
                case ElementIds.COLOUR -> this.colorInfo = readColorInfo(reader, reader.getDataPosition(), next);
                default -> {}
            }
        }
    }

    private static int readSize(EbmlReader reader) throws IOException {
        return (int) reader.readUnsigned(0, 0, MAX_SIZE);
    }

    private static ColorInfo readColorInfo(EbmlReader reader, long position, long end) throws IOException {
        int primaries = ColorInfo.UNSPECIFIED;
        int transferCharacteristics = ColorInfo.UNSPECIFIED;
        int matrixCoefficients = ColorInfo.UNSPECIFIED;
        int range = 0;
        int bitsPerChannel = 0;
        for (long child = position; reader.readChild(child, end); child = reader.getDataEnd()) {
            switch (reader.getId()) {
                case ElementIds.PRIMARIES -> primaries = (int) reader.readUnsigned(ColorInfo.UNSPECIFIED, 0, 255);
                case ElementIds.TRANSFER_CHARACTERISTICS -> transferCharacteristics = (int) reader.readUnsigned(ColorInfo.UNSPECIFIED, 0, 255);
                case ElementIds.MATRIX_COEFFICIENTS -> matrixCoefficients = (int) reader.readUnsigned(ColorInfo.UNSPECIFIED, 0, 255);
                case ElementIds.RANGE -> range = (int) reader.readUnsigned(0, 0, 3);
                case ElementIds.BITS_PER_CHANNEL -> bitsPerChannel = (int) reader.readUnsigned(0, 0, 255);
                default -> {}
            }
        }
        return new ColorInfo(primaries, transferCharacteristics, matrixCoefficients, range, bitsPerChannel);
    }

    /**
     * Width that the whole picture should get shown with, in pixels.
     */
    int getDisplayWidth() {
        double visibleWidth = getVisibleSize(this.width, this.horizontalCrop);
        double visibleHeight = getVisibleSize(this.height, this.verticalCrop);
        double displayWidth = visibleWidth;
        if (this.displayUnit == UNIT_PIXELS) {
            if (this.displayWidth > 0) displayWidth = this.displayWidth;
        } else if (this.hasAspectRatio()) {
            displayWidth = visibleHeight * this.displayWidth / this.displayHeight;
        }
        return addCrop(displayWidth, this.width, visibleWidth);
    }

    int getDisplayHeight() {
        double visibleHeight = getVisibleSize(this.height, this.verticalCrop);
        return addCrop((this.displayUnit == UNIT_PIXELS && this.displayHeight > 0) ? this.displayHeight : visibleHeight, this.height, visibleHeight);
    }

    /**
     * All units except for pixels (centimeters, inches, aspect ratio) only say something about the aspect ratio here.
     */
    private boolean hasAspectRatio() {
        return this.displayUnit <= UNIT_ASPECT_RATIO && this.displayWidth > 0 && this.displayHeight > 0;
    }

    private static int getVisibleSize(int size, int crop) {
        // Values that leave nothing over are broken
        return (crop < size) ? size - crop : size;
    }

    /**
     * The display size in the file belongs to the cropped picture. The picture gets shown with the parts that should get cropped, which are nearly always black, so the display size has to grow by
     * the same factor. Otherwise, the picture would look distorted.
     */
    private static int addCrop(double displaySize, int size, double visibleSize) {
        double result = (visibleSize > 0) ? displaySize * size / visibleSize : displaySize;
        return (displaySize > 0) ? (int) Math.max(1, Math.min(MAX_SIZE, Math.round(result))) : 0;
    }

}
