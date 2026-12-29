package de.keksuccino.persephone.file.woff2;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Restores the {@code glyf} and {@code loca} tables of a font, which contain the outlines of all glyphs and where they are.<br><br>
 *
 * WOFF2 doesn't store one glyph after another. It has a separate stream for every kind of data, like the number of points or their positions, because similar data compresses better if it's close together. The bounding boxes of
 * most glyphs are missing, because their points already tell them.
 */
final class GlyphRestorer {

    private static final int HEADER_SIZE = 36;
    private static final int GLYPH_HEADER_SIZE = 10;
    /** The first number of glyphs that consist of other glyphs. */
    private static final int COMPOSITE = -1;
    private static final int MAX_POINTS = 1 << 16;
    /** Offsets with 2 bytes are half as large as the real ones. */
    private static final int MAX_SHORT_OFFSET = 0xFFFF * 2;

    /** Flags for the points of normal fonts. */
    private static final int ON_CURVE = 0x01;
    private static final int X_SHORT = 0x02;
    private static final int Y_SHORT = 0x04;
    private static final int REPEAT = 0x08;
    /** The sign of a short distance, or that the coordinate is the same as the one before. */
    private static final int X_SAME = 0x10;
    private static final int Y_SAME = 0x20;
    private static final int OVERLAP = 0x40;
    private static final int MAX_REPEATS = 255;

    /** Flags for the parts of composite glyphs. */
    private static final int ARGUMENTS_ARE_WORDS = 0x0001;
    private static final int HAS_SCALE = 0x0008;
    private static final int MORE_COMPONENTS = 0x0020;
    private static final int HAS_X_AND_Y_SCALE = 0x0040;
    private static final int HAS_MATRIX = 0x0080;
    private static final int HAS_INSTRUCTIONS = 0x0100;

    /**
     * How the distance from one point to the next is stored in WOFF2, for all 128 ways to do it. It's a big-endian number with 1 to 4 bytes, which has the X distance in its upper bits, and the Y distance in its lower ones.
     * The distances still get something added, and then maybe negated.
     */
    private static final byte[] DISTANCE_SIZES = new byte[128];
    private static final byte[] X_SHIFTS = new byte[128];
    private static final byte[] Y_SHIFTS = new byte[128];
    private static final int[] X_MASKS = new int[128];
    private static final int[] Y_MASKS = new int[128];
    private static final short[] X_ADDITIONS = new short[128];
    private static final short[] Y_ADDITIONS = new short[128];

    static {
        for (int i = 0; i < 10; i++) {
            addDistance(i, 0, 8, 0, (i >> 1) << 8);
            addDistance(10 + i, 8, 0, (i >> 1) << 8, 0);
        }
        for (int i = 0; i < 64; i++) {
            addDistance(20 + i, 4, 4, 1 + ((i >> 4) * 16), 1 + (((i >> 2) & 3) * 16));
        }
        for (int i = 0; i < 36; i++) {
            addDistance(84 + i, 8, 8, 1 + ((i / 12) << 8), 1 + (((i % 12) >> 2) << 8));
        }
        for (int i = 0; i < 4; i++) {
            addDistance(120 + i, 12, 12, 0, 0);
            addDistance(124 + i, 16, 16, 0, 0);
        }
    }

    private final byte[] packed;
    private final FontWriter out;
    private final Woff2Table glyf;
    private final Woff2Table loca;
    private final int glyphCount;
    private final boolean longOffsets;
    private final Stream contourCounts;
    private final Stream pointCounts;
    private final Stream pointFlags;
    /** The positions of the points, and the lengths of the instructions. */
    private final Stream positions;
    private final Stream components;
    /** Where the bits start that tell for every glyph if its bounding box is stored. The boxes themselves come after them. */
    private final int boxBits;
    private final Stream boxes;
    private final Stream instructions;
    /** Where the bits start that tell for every glyph if its contours overlap. -1 if the font doesn't have them. */
    private final int overlapBits;

    /** The points of the current glyph in the format of normal fonts. */
    private byte[] flagBuffer = new byte[256];
    private byte[] xBuffer = new byte[512];
    private byte[] yBuffer = new byte[512];
    private int flagSize;
    private int xSize;
    private int ySize;
    private int minX;
    private int minY;
    private int maxX;
    private int maxY;

    GlyphRestorer(byte @NotNull [] packed, @NotNull Woff2Table glyf, @NotNull Woff2Table loca, @NotNull FontWriter out) throws IOException {
        this.packed = packed;
        this.glyf = glyf;
        this.loca = loca;
        this.out = out;
        if (glyf.packedLength < HEADER_SIZE) throw Woff2Reader.createException("outlines without a header");
        int start = glyf.packedOffset;
        this.glyphCount = this.readShort(start + 4) & 0xFFFF;
        this.longOffsets = hasLongOffsets(packed, glyf);
        this.contourCounts = new Stream(start + HEADER_SIZE, start + 8);
        this.pointCounts = new Stream(this.contourCounts.end, start + 12);
        this.pointFlags = new Stream(this.pointCounts.end, start + 16);
        this.positions = new Stream(this.pointFlags.end, start + 20);
        this.components = new Stream(this.positions.end, start + 24);
        this.boxes = new Stream(this.components.end, start + 28);
        this.instructions = new Stream(this.boxes.end, start + 32);
        this.boxBits = this.boxes.position;
        this.boxes.position += ((this.glyphCount + 31) >> 5) * 4;
        this.overlapBits = ((this.readShort(start + 2) & 1) != 0) ? this.instructions.end : -1;
        int end = this.instructions.end + ((this.overlapBits >= 0) ? ((this.glyphCount + 7) >> 3) : 0);
        if ((end > (start + glyf.packedLength)) || (this.contourCounts.end != (this.contourCounts.position + (this.glyphCount * 2)))) throw Woff2Reader.createException("outlines with a wrong size");
    }

    private static void addDistance(int index, int xBits, int yBits, int xAddition, int yAddition) {
        int size = (xBits + yBits + 7) >> 3;
        DISTANCE_SIZES[index] = (byte) size;
        X_SHIFTS[index] = (byte) (32 - xBits);
        Y_SHIFTS[index] = (byte) (32 - xBits - yBits);
        X_MASKS[index] = (1 << xBits) - 1;
        Y_MASKS[index] = (1 << yBits) - 1;
        X_ADDITIONS[index] = (short) xAddition;
        Y_ADDITIONS[index] = (short) yAddition;
    }

    /**
     * If the offsets of the glyphs have 4 bytes instead of 2.
     */
    static boolean hasLongOffsets(byte @NotNull [] packed, @NotNull Woff2Table glyf) {
        return (short) ByteAccess.BIG_ENDIAN_SHORTS.get(packed, glyf.packedOffset + 6) != 0;
    }

    void restore() throws IOException {
        int locaLength = (this.glyphCount + 1) * (this.longOffsets ? 4 : 2);
        if ((this.loca.packedLength != 0) || (this.loca.originalLength != locaLength)) throw Woff2Reader.createException("offsets with a wrong size");
        this.out.reserve(locaLength);
        this.loca.offset = this.out.position;
        this.loca.length = locaLength;
        this.out.position += locaLength;
        this.out.align();
        this.glyf.offset = this.out.position;
        for (int glyph = 0; glyph < this.glyphCount; glyph++) {
            this.writeOffset(glyph);
            int contourCount = this.contourCounts.readShort();
            boolean hasBox = this.hasBit(this.boxBits, glyph);
            if (contourCount == 0) {
                if (hasBox) throw Woff2Reader.createException("empty glyph with a bounding box");
                continue;
            }
            if (contourCount == COMPOSITE) {
                if (!hasBox) throw Woff2Reader.createException("composite glyph without a bounding box");
                this.restoreComposite();
            } else {
                if (contourCount < 0) throw Woff2Reader.createException("glyph of an unknown kind");
                this.restoreSimple(contourCount, hasBox, (this.overlapBits >= 0) && this.hasBit(this.overlapBits, glyph));
            }
            this.out.align();
        }
        this.writeOffset(this.glyphCount);
        this.glyf.length = this.out.position - this.glyf.offset;
        for (Stream stream : new Stream[]{this.pointCounts, this.pointFlags, this.positions, this.components, this.boxes, this.instructions}) {
            if (stream.position > stream.end) throw Woff2Reader.createException("outlines are cut off");
        }
    }

    private void writeOffset(int glyph) throws IOException {
        int offset = this.out.position - this.glyf.offset;
        if (this.longOffsets) {
            ByteAccess.BIG_ENDIAN_INTS.set(this.out.data, this.loca.offset + (glyph * 4), offset);
        } else {
            if (offset > MAX_SHORT_OFFSET) throw Woff2Reader.createException("outlines are too large for their offsets");
            ByteAccess.BIG_ENDIAN_SHORTS.set(this.out.data, this.loca.offset + (glyph * 2), (short) (offset >> 1));
        }
    }

    private boolean hasBit(int bits, int glyph) {
        return ((this.packed[bits + (glyph >> 3)] << (glyph & 7)) & 0x80) != 0;
    }

    private int readShort(int offset) {
        return (short) ByteAccess.BIG_ENDIAN_SHORTS.get(this.packed, offset);
    }

    private void restoreComposite() throws IOException {
        this.out.reserve(GLYPH_HEADER_SIZE);
        this.out.writeShort(COMPOSITE);
        this.boxes.copyTo(this.out, 8);
        boolean hasInstructions = false;
        int flags;
        do {
            flags = this.readShort(this.components.position);
            hasInstructions |= (flags & HAS_INSTRUCTIONS) != 0;
            int size = ((flags & ARGUMENTS_ARE_WORDS) != 0) ? 8 : 6;
            if ((flags & HAS_SCALE) != 0) size += 2;
            else if ((flags & HAS_X_AND_Y_SCALE) != 0) size += 4;
            else if ((flags & HAS_MATRIX) != 0) size += 8;
            this.out.reserve(size);
            this.components.copyTo(this.out, size);
        } while ((flags & MORE_COMPONENTS) != 0);
        if (hasInstructions) this.writeInstructions(this.positions.readCompactShort(), 0);
    }

    private void restoreSimple(int contourCount, boolean hasBox, boolean overlaps) throws IOException {
        this.out.reserve(GLYPH_HEADER_SIZE + (contourCount * 2));
        this.out.writeShort(contourCount);
        int box = this.out.position;
        this.out.position += 8;
        int pointCount = 0;
        for (int i = 0; i < contourCount; i++) {
            pointCount += this.pointCounts.readCompactShort();
            if (pointCount > MAX_POINTS) throw Woff2Reader.createException("glyph with too many points");
            this.out.writeShort(pointCount - 1);
        }
        if (pointCount > (this.pointFlags.end - this.pointFlags.position)) throw Woff2Reader.createException("outlines are cut off");
        this.convertPoints(pointCount, overlaps ? OVERLAP : 0);
        this.writeInstructions(this.positions.readCompactShort(), this.flagSize + this.xSize + this.ySize);
        this.out.writeBytes(this.flagBuffer, 0, this.flagSize);
        this.out.writeBytes(this.xBuffer, 0, this.xSize);
        this.out.writeBytes(this.yBuffer, 0, this.ySize);
        int end = this.out.position;
        this.out.position = box;
        if (hasBox) {
            this.boxes.copyTo(this.out, 8);
        } else {
            this.out.writeShort(this.minX);
            this.out.writeShort(this.minY);
            this.out.writeShort(this.maxX);
            this.out.writeShort(this.maxY);
        }
        this.out.position = end;
    }

    /**
     * @param following how many bytes come after the instructions
     */
    private void writeInstructions(int length, int following) throws IOException {
        this.out.reserve(2 + length + following);
        this.out.writeShort(length);
        this.instructions.copyTo(this.out, length);
    }

    /**
     * Converts the points of a glyph into the format of normal fonts, with as few bytes as possible for every point, and calculates the bounding box.
     *
     * @param extraFlag for the first point
     */
    private void convertPoints(int count, int extraFlag) {
        if (this.flagBuffer.length < count) {
            int size = Math.max(count, this.flagBuffer.length * 2);
            this.flagBuffer = new byte[size];
            this.xBuffer = new byte[size * 2];
            this.yBuffer = new byte[size * 2];
        }
        byte[] packed = this.packed;
        byte[] flagBuffer = this.flagBuffer;
        byte[] xBuffer = this.xBuffer;
        byte[] yBuffer = this.yBuffer;
        int source = this.positions.position;
        int firstFlag = this.pointFlags.position;
        int flagSize = 0;
        int xSize = 0;
        int ySize = 0;
        int x = 0;
        int y = 0;
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int lastFlag = -1;
        int repeats = 0;
        for (int i = 0; i < count; i++) {
            int kind = packed[firstFlag + i];
            int flag = extraFlag | ((kind >= 0) ? ON_CURVE : 0);
            extraFlag = 0;
            kind &= 0x7F;
            // Never reads behind the end of the array, because the streams after this one have at least 4 bytes
            int distances = (int) ByteAccess.BIG_ENDIAN_INTS.get(packed, source);
            source += DISTANCE_SIZES[kind];
            int distanceX = ((distances >>> X_SHIFTS[kind]) & X_MASKS[kind]) + X_ADDITIONS[kind];
            int distanceY = ((distances >>> Y_SHIFTS[kind]) & Y_MASKS[kind]) + Y_ADDITIONS[kind];
            // The lowest bits are the signs. If there is only one distance, its sign is always the lowest one.
            if (distanceX != 0) {
                boolean positive = (kind & 1) != 0;
                x += positive ? distanceX : -distanceX;
                if (distanceX < 256) {
                    flag |= positive ? (X_SHORT | X_SAME) : X_SHORT;
                    xBuffer[xSize++] = (byte) distanceX;
                } else {
                    ByteAccess.BIG_ENDIAN_SHORTS.set(xBuffer, xSize, (short) (positive ? distanceX : -distanceX));
                    xSize += 2;
                }
            } else {
                flag |= X_SAME;
            }
            if (distanceY != 0) {
                boolean positive = (((kind < 10) ? kind : (kind >> 1)) & 1) != 0;
                y += positive ? distanceY : -distanceY;
                if (distanceY < 256) {
                    flag |= positive ? (Y_SHORT | Y_SAME) : Y_SHORT;
                    yBuffer[ySize++] = (byte) distanceY;
                } else {
                    ByteAccess.BIG_ENDIAN_SHORTS.set(yBuffer, ySize, (short) (positive ? distanceY : -distanceY));
                    ySize += 2;
                }
            } else {
                flag |= Y_SAME;
            }
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            if ((flag != lastFlag) || (repeats == MAX_REPEATS)) {
                flagBuffer[flagSize++] = (byte) flag;
                lastFlag = flag;
                repeats = 0;
            } else if (repeats++ == 0) {
                flagBuffer[flagSize - 1] |= REPEAT;
                flagBuffer[flagSize++] = 1;
            } else {
                flagBuffer[flagSize - 1] = (byte) repeats;
            }
        }
        this.positions.position = source;
        this.pointFlags.position += count;
        this.flagSize = flagSize;
        this.xSize = xSize;
        this.ySize = ySize;
        this.minX = (count == 0) ? 0 : minX;
        this.minY = (count == 0) ? 0 : minY;
        this.maxX = (count == 0) ? 0 : maxX;
        this.maxY = (count == 0) ? 0 : maxY;
    }

    /**
     * One of the streams of the table. Broken fonts can read a bit too much, which gets noticed at the end.
     */
    private final class Stream {

        private int position;
        private final int end;

        /**
         * @param size where the size of the stream is
         */
        private Stream(int start, int size) throws IOException {
            int length = (int) ByteAccess.BIG_ENDIAN_INTS.get(GlyphRestorer.this.packed, size);
            if ((length < 0) || (length > (GlyphRestorer.this.packed.length - start))) throw Woff2Reader.createException("outlines with a wrong size");
            this.position = start;
            this.end = start + length;
        }

        private int readShort() {
            int value = GlyphRestorer.this.readShort(this.position);
            this.position += 2;
            return value;
        }

        /**
         * A number with up to 16 bits, where small ones only need one byte.
         */
        private int readCompactShort() {
            byte[] packed = GlyphRestorer.this.packed;
            int code = packed[this.position++] & 0xFF;
            if (code < 253) return code;
            int value = packed[this.position++] & 0xFF;
            return (code == 253) ? ((value << 8) | (packed[this.position++] & 0xFF)) : (value + ((code == 254) ? 506 : 253));
        }

        private void copyTo(@NotNull FontWriter out, int length) {
            out.writeBytes(GlyphRestorer.this.packed, this.position, length);
            this.position += length;
        }

    }

}
