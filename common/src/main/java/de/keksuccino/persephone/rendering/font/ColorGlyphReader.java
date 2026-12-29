package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.rendering.font.color.ColorGlyph;
import de.keksuccino.persephone.rendering.font.color.ColorPaintReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.Shape;
import java.nio.ByteBuffer;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * Reads colored glyphs, which AWT can't. Fonts have them in two different ways:
 *
 * <ul>
 *     <li>As colored shapes, in the tables {@code COLR} and {@code CPAL}, like in the current version of Noto Color Emoji and in Twemoji. {@link ColorPaintReader} reads them.</li>
 *     <li>As images, in the tables {@code CBLC} (<a href="https://learn.microsoft.com/typography/opentype/spec/cblc">specification</a>) and {@code CBDT}
 *     (<a href="https://learn.microsoft.com/typography/opentype/spec/cbdt">specification</a>) like in older versions of Noto Color Emoji, or in {@code sbix}
 *     (<a href="https://learn.microsoft.com/typography/opentype/spec/sbix">specification</a>) like in Apple Color Emoji.</li>
 * </ul>
 *
 * <p>A font can have its images for multiple text sizes. All images for one size are a "strike", and the "ppem" of a strike (pixels per em) is this text size in pixels.</p>
 *
 * <p>{@code CBLC} only says where the images are in {@code CBDT}. Its index formats 1 to 5 are different ways to store these places. The image formats 17 to 19 are all PNG files, and only differ in
 * where the size and the position of the image are: right in front of it (17 and 18), or in {@code CBLC} (19). In {@code sbix}, glyphs with the type {@code dupe} use the image of another glyph.</p>
 */
final class ColorGlyphReader {

    private static final int IMAGE_TYPE_PNG = OpenTypeTables.tag("png ");
    private static final int IMAGE_TYPE_JPG = OpenTypeTables.tag("jpg ");
    private static final int IMAGE_TYPE_DUPE = OpenTypeTables.tag("dupe");
    private static final byte[] NO_IMAGE_DATA = new byte[0];

    /** All other tables only matter for images. */
    private static final Set<String> TABLES_OF_SHAPES = Set.of("COLR", "CPAL");

    private final OpenTypeTables tables;
    private final ByteBuffer data;
    private final int cblc;
    private final int cbdt;
    private final int sbix;
    private final int numGlyphs;
    /** NULL if the font has no glyphs that consist of shapes. */
    @Nullable
    private final ColorPaintReader shapes;

    private ColorGlyphReader(@NotNull OpenTypeTables file, @NotNull IntFunction<Shape> outlines) {
        // Fonts with shapes are mostly outlines, which AWT keeps on its own
        OpenTypeTables tables = (file.has("CBDT") || file.has("sbix")) ? file : file.copyOnly(TABLES_OF_SHAPES);
        this.tables = tables;
        this.data = tables.data();
        int cblcOffset = tables.offsetOf("CBLC");
        int cbdtOffset = tables.offsetOf("CBDT");
        boolean hasCbdt = (cblcOffset >= 0) && (cbdtOffset >= 0);
        this.cblc = hasCbdt ? cblcOffset : -1;
        this.cbdt = hasCbdt ? cbdtOffset : -1;
        this.sbix = tables.offsetOf("sbix");
        this.numGlyphs = tables.numGlyphs();
        int colrOffset = tables.offsetOf("COLR");
        int cpalOffset = tables.offsetOf("CPAL");
        ColorPaintReader shapes = ((colrOffset >= 0) && (cpalOffset >= 0)) ? new ColorPaintReader(this.data, colrOffset, cpalOffset, outlines) : null;
        this.shapes = ((shapes != null) && shapes.hasGlyphs()) ? shapes : null;
    }

    /**
     * @param outlines returns the outline of a glyph in the units of the font, with Y going down
     * @return NULL if the font has no colored glyphs that can get read
     */
    @Nullable
    static ColorGlyphReader create(@NotNull OpenTypeTables tables, @NotNull IntFunction<Shape> outlines) {
        if (!tables.has("CBDT") && !tables.has("sbix") && !tables.has("COLR")) return null;
        try {
            ColorGlyphReader reader = new ColorGlyphReader(tables, outlines);
            return (reader.hasImages() || (reader.shapes != null)) ? reader : null;
        } catch (IndexOutOfBoundsException ex) {
            return null;
        }
    }

    /**
     * The tables that belong to the glyphs. It's only the whole file if it has {@linkplain #hasImages() images}, which are nearly everything in there.
     */
    @NotNull
    OpenTypeTables tables() {
        return this.tables;
    }

    boolean hasImages() {
        return (this.cbdt >= 0) || (this.sbix >= 0);
    }

    boolean hasColorGlyph(int glyphId) {
        try {
            if (this.shapes != null && this.shapes.hasGlyph(glyphId)) {
                return true;
            }
            if (this.cbdt >= 0 && this.findCbdtImage(this.findCbdtStrike(Float.MAX_VALUE), glyphId, false) != null) {
                return true;
            }
            return this.sbix >= 0 && this.findSbixImage(this.findSbixStrike(Float.MAX_VALUE), glyphId, true, false) != null;
        } catch (IndexOutOfBoundsException ex) {
            return false;
        }
    }

    /**
     * Returns the shapes of a glyph, or NULL if it doesn't consist of shapes.
     */
    @Nullable
    ColorGlyph findShapes(int glyphId) {
        return (this.shapes != null) ? this.shapes.read(glyphId) : null;
    }

    /**
     * Returns the image of a glyph that fits best to a text size. That's the smallest one that is at least as big as the text, so images only get bigger if there is no other option.
     *
     * @param targetPpem the text size in pixels
     * @return NULL if the glyph has no image in this size, or if it's broken
     */
    @Nullable
    EmbeddedBitmap findBitmap(int glyphId, float targetPpem) {
        try {
            if (this.cbdt >= 0) {
                EmbeddedBitmap bitmap = this.findCbdtImage(this.findCbdtStrike(targetPpem), glyphId, true);
                if (bitmap != null) {
                    return bitmap;
                }
            }
            if (this.sbix >= 0) {
                return this.findSbixImage(this.findSbixStrike(targetPpem), glyphId, true, true);
            }
        } catch (IndexOutOfBoundsException ex) {
            return null;
        }
        return null;
    }

    private int findCbdtStrike(float targetPpem) {
        int numSizes = this.data.getInt(this.cblc + 4);
        int best = -1;
        int bestPpem = 0;
        int largest = -1;
        int largestPpem = -1;
        for (int i = 0; i < numSizes; i++) {
            int size = this.cblc + 8 + (i * 48);
            int ppem = this.data.get(size + 45) & 0xFF;
            int bitDepth = this.data.get(size + 46) & 0xFF;
            if (bitDepth != 32) {
                continue;
            }
            if (ppem >= targetPpem && (best < 0 || ppem < bestPpem)) {
                best = size;
                bestPpem = ppem;
            }
            if (ppem > largestPpem) {
                largest = size;
                largestPpem = ppem;
            }
        }
        return (best >= 0) ? best : largest;
    }

    @Nullable
    private EmbeddedBitmap findCbdtImage(int strike, int glyphId, boolean readImageData) {
        if (strike < 0) {
            return null;
        }
        int ppem = this.data.get(strike + 45) & 0xFF;
        int subTableArray = this.cblc + this.data.getInt(strike);
        int numSubTables = this.data.getInt(strike + 8);
        for (int i = 0; i < numSubTables; i++) {
            int entry = subTableArray + (i * 8);
            int firstGlyph = this.data.getShort(entry) & 0xFFFF;
            int lastGlyph = this.data.getShort(entry + 2) & 0xFFFF;
            if (glyphId < firstGlyph || glyphId > lastGlyph) {
                continue;
            }
            int header = subTableArray + this.data.getInt(entry + 4);
            int indexFormat = this.data.getShort(header) & 0xFFFF;
            int imageFormat = this.data.getShort(header + 2) & 0xFFFF;
            int imageDataOffset = this.cbdt + this.data.getInt(header + 4);
            int imageStart;
            int imageLength;
            int sharedMetrics = -1;
            switch (indexFormat) {
                case 1 -> {
                    int offsets = header + 8 + ((glyphId - firstGlyph) * 4);
                    imageStart = this.data.getInt(offsets);
                    imageLength = this.data.getInt(offsets + 4) - imageStart;
                }
                case 2 -> {
                    imageLength = this.data.getInt(header + 8);
                    imageStart = (glyphId - firstGlyph) * imageLength;
                    sharedMetrics = header + 12;
                }
                case 3 -> {
                    int offsets = header + 8 + ((glyphId - firstGlyph) * 2);
                    imageStart = this.data.getShort(offsets) & 0xFFFF;
                    imageLength = (this.data.getShort(offsets + 2) & 0xFFFF) - imageStart;
                }
                case 4 -> {
                    int numGlyphPairs = this.data.getInt(header + 8);
                    int pairs = header + 12;
                    int index = this.binarySearchGlyph(pairs, 4, numGlyphPairs, glyphId);
                    if (index < 0) {
                        return null;
                    }
                    imageStart = this.data.getShort(pairs + (index * 4) + 2) & 0xFFFF;
                    imageLength = (this.data.getShort(pairs + ((index + 1) * 4) + 2) & 0xFFFF) - imageStart;
                }
                case 5 -> {
                    imageLength = this.data.getInt(header + 8);
                    sharedMetrics = header + 12;
                    int numIds = this.data.getInt(header + 20);
                    int index = this.binarySearchGlyph(header + 24, 2, numIds, glyphId);
                    if (index < 0) {
                        return null;
                    }
                    imageStart = index * imageLength;
                }
                default -> {
                    return null;
                }
            }
            if (imageLength <= 0) {
                return null;
            }
            return this.readCbdtImage(imageDataOffset + imageStart, imageFormat, sharedMetrics, ppem, readImageData);
        }
        return null;
    }

    @Nullable
    private EmbeddedBitmap readCbdtImage(int glyphData, int imageFormat, int sharedMetrics, int ppem, boolean readImageData) {
        int metrics;
        int lengthField;
        switch (imageFormat) {
            case 17 -> {
                metrics = glyphData;
                lengthField = glyphData + 5;
            }
            case 18 -> {
                metrics = glyphData;
                lengthField = glyphData + 8;
            }
            case 19 -> {
                if (sharedMetrics < 0) {
                    return null;
                }
                metrics = sharedMetrics;
                lengthField = glyphData;
            }
            default -> {
                return null;
            }
        }
        // Small and big glyph metrics share their first fields: height, width, (hori)BearingX
        int bearingX = this.data.get(metrics + 2);
        int length = this.data.getInt(lengthField);
        if (length <= 0) {
            return null;
        }
        return new EmbeddedBitmap(ppem, readImageData ? this.copy(lengthField + 4, length) : NO_IMAGE_DATA, bearingX);
    }

    private int findSbixStrike(float targetPpem) {
        int numStrikes = this.data.getInt(this.sbix + 4);
        int best = -1;
        int bestPpem = 0;
        int largest = -1;
        int largestPpem = -1;
        for (int i = 0; i < numStrikes; i++) {
            int strike = this.sbix + this.data.getInt(this.sbix + 8 + (i * 4));
            int ppem = this.data.getShort(strike) & 0xFFFF;
            if (ppem >= targetPpem && (best < 0 || ppem < bestPpem)) {
                best = strike;
                bestPpem = ppem;
            }
            if (ppem > largestPpem) {
                largest = strike;
                largestPpem = ppem;
            }
        }
        return (best >= 0) ? best : largest;
    }

    @Nullable
    private EmbeddedBitmap findSbixImage(int strike, int glyphId, boolean followDuplicates, boolean readImageData) {
        if (strike < 0 || glyphId < 0 || glyphId >= this.numGlyphs) {
            return null;
        }
        int ppem = this.data.getShort(strike) & 0xFFFF;
        int start = this.data.getInt(strike + 4 + (glyphId * 4));
        int end = this.data.getInt(strike + 4 + ((glyphId + 1) * 4));
        int length = end - start;
        if (length <= 8) {
            return null;
        }
        int glyphData = strike + start;
        int originX = this.data.getShort(glyphData);
        int graphicType = this.data.getInt(glyphData + 4);
        if (graphicType == IMAGE_TYPE_DUPE && followDuplicates) {
            return this.findSbixImage(strike, this.data.getShort(glyphData + 8) & 0xFFFF, false, readImageData);
        }
        if (graphicType != IMAGE_TYPE_PNG && graphicType != IMAGE_TYPE_JPG) {
            return null;
        }
        return new EmbeddedBitmap(ppem, readImageData ? this.copy(glyphData + 8, length - 8) : NO_IMAGE_DATA, originX);
    }

    private int binarySearchGlyph(int array, int stride, int count, int glyphId) {
        int low = 0;
        int high = count - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int value = this.data.getShort(array + (mid * stride)) & 0xFFFF;
            if (value < glyphId) {
                low = mid + 1;
            } else if (value > glyphId) {
                high = mid - 1;
            } else {
                return mid;
            }
        }
        return -1;
    }

    @NotNull
    private byte[] copy(int offset, int length) {
        byte[] bytes = new byte[length];
        this.data.get(offset, bytes, 0, length);
        return bytes;
    }

    /**
     * An encoded (PNG or JPEG) image of a glyph, which {@link ColorGlyphCache#decodeImage} decodes.
     *
     * @param ppem the text size in pixels the image is made for
     * @param offsetX the left edge of the image relative to the position on the baseline, in pixels of the image
     */
    record EmbeddedBitmap(int ppem, @NotNull byte[] imageData, int offsetX) {
    }

}
