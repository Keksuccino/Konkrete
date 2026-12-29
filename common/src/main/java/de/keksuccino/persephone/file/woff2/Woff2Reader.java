package de.keksuccino.persephone.file.woff2;

import de.keksuccino.persephone.file.brotli.BrotliDecoder;
import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Turns WOFF2 files into normal TrueType and OpenType files, which is what everything else can read. WOFF2 is the format for fonts on websites (<a href="https://www.w3.org/TR/WOFF2/">specification</a>): all tables get
 * compressed together, and the outlines get stored in a way that compresses better. Works with single fonts and collections. The result looks exactly like the original font, but its bytes don't have to be the same.<br><br>
 *
 * The file gets read piece by piece, so it never is in the memory completely.
 */
@ApiStatus.Internal
public final class Woff2Reader {

    /** Fonts with all characters of all East Asian languages have around 100 MB. */
    private static final int DEFAULT_MAX_SIZE = 256 * 1024 * 1024;
    private static final int SIGNATURE = 0x774F4632;
    private static final int COLLECTION = 0x74746366;
    private static final int COLLECTION_VERSION = 0x00010000;
    /** Real collections have up to a few hundred fonts. */
    private static final int MAX_FONTS = 4096;
    /** Number of a table without a known name. The name follows then. */
    private static final int UNKNOWN_TAG = 63;
    private static final int CHECKSUM_OF_FILES = 0xB1B0AFBA;
    private static final int CHECKSUM_ADJUSTMENT_OFFSET = 8;
    private static final int MIN_READ_SIZE = 8 * 1024;

    private final DataInputStream in;
    private final int maxSize;
    private Woff2Table[] tables = new Woff2Table[0];

    private Woff2Reader(@NotNull InputStream in, int maxSize) {
        this.in = new DataInputStream(in);
        this.maxSize = maxSize;
    }

    /**
     * Reads a font file. WOFF2 files get turned into normal ones. All others stay like they are, and nobody checks if they really are fonts. That includes the older WOFF 1, which doesn't get
     * unpacked. The start of the file tells what it is, so its name doesn't matter.<br><br>
     *
     * WOFF2 files can have up to 256 MB after unpacking. All others get read completely, no matter how large they are. The caller has to close the stream.
     */
    public static byte @NotNull [] readFont(@NotNull InputStream in) throws IOException {
        byte[] start = in.readNBytes(4);
        return isWoff2(start) ? new Woff2Reader(in, DEFAULT_MAX_SIZE).read() : readRest(in, start);
    }

    /**
     * Unpacks a WOFF2 file. The caller has to close the stream.
     *
     * @param maxSize the largest size of the unpacked data. It never needs much more memory than three times that, no matter what is in the file.
     * @throws IOException if the file is no WOFF2 font, broken, or larger than allowed
     */
    public static byte @NotNull [] unpack(@NotNull InputStream in, int maxSize) throws IOException {
        if (!isWoff2(in.readNBytes(4))) throw new IOException("The file is no WOFF2 font");
        return new Woff2Reader(in, maxSize).read();
    }

    /**
     * @param start the first 4 bytes of a file. It can also be shorter or longer.
     */
    public static boolean isWoff2(byte @NotNull [] start) {
        return (start.length >= 4) && ((int) ByteAccess.BIG_ENDIAN_INTS.get(start, 0) == SIGNATURE);
    }

    /**
     * Does the same as {@link InputStream#readAllBytes()}, but that needs twice the memory for most kinds of streams.
     */
    private static byte @NotNull [] readRest(@NotNull InputStream in, byte @NotNull [] start) throws IOException {
        // Files in JARs and on the disk tell exactly how long they are
        byte[] data = Arrays.copyOf(start, start.length + Math.clamp(in.available(), MIN_READ_SIZE, DEFAULT_MAX_SIZE));
        int size = start.length;
        while (true) {
            size += in.readNBytes(data, size, data.length - size);
            if (size < data.length) return Arrays.copyOf(data, size);
            int next = in.read();
            if (next < 0) return data;
            data = Arrays.copyOf(data, Math.addExact(size, size / 2));
            data[size++] = (byte) next;
        }
    }

    private byte @NotNull [] read() throws IOException {
        try {
            int version = this.in.readInt();
            // Length of the file
            this.in.skipNBytes(4L);
            this.tables = new Woff2Table[this.in.readUnsignedShort()];
            // Everything else in the header is about parts that nobody needs, and sizes that don't have to be right
            this.in.skipNBytes(34L);
            int packedSize = this.readTables();
            Font[] fonts = (version == COLLECTION) ? this.readCollection() : new Font[]{new Font(version, this.tables)};
            return this.build(fonts, version == COLLECTION, BrotliDecoder.decode(this.in, packedSize));
        } catch (EOFException ex) {
            throw ex;
        } catch (IndexOutOfBoundsException | NegativeArraySizeException | ArithmeticException ex) {
            throw new IOException("The WOFF2 font is broken", ex);
        }
    }

    /**
     * @return the size of all tables together, in the format of WOFF2
     */
    private int readTables() throws IOException {
        long packedSize = 0L;
        for (int i = 0; i < this.tables.length; i++) {
            int flags = this.in.readUnsignedByte();
            int number = flags & 63;
            int tag = (number == UNKNOWN_TAG) ? this.in.readInt() : Woff2Table.getKnownTag(number);
            int version = flags >> 6;
            boolean outlines = (tag == Woff2Table.GLYF) || (tag == Woff2Table.LOCA);
            // For outlines, 3 is the normal format and 0 the special one. For all other tables, 0 is the normal format.
            boolean transformed = outlines ? (version == 0) : (version == 1);
            if ((outlines ? ((version != 0) && (version != 3)) : (version != 0)) && !((tag == Woff2Table.HMTX) && transformed)) throw new IOException("The WOFF2 font has a table in an unknown format");
            int originalLength = this.readLength();
            int packedLength = transformed ? this.readLength() : originalLength;
            this.tables[i] = new Woff2Table(tag, transformed, originalLength, (int) packedSize, packedLength);
            packedSize += packedLength;
            if (packedSize > this.maxSize) throw createSizeException();
        }
        return (int) packedSize;
    }

    private Font @NotNull [] readCollection() throws IOException {
        this.in.skipNBytes(4L);
        int count = this.readShort();
        if (count > MAX_FONTS) throw createException("too many fonts");
        Font[] fonts = new Font[count];
        long directorySize = 0L;
        for (int i = 0; i < count; i++) {
            int tableCount = this.readShort();
            directorySize += getDirectorySize(tableCount);
            // A few bytes per font can list all tables again
            if (directorySize > this.maxSize) throw createSizeException();
            Woff2Table[] tables = new Woff2Table[tableCount];
            int version = this.in.readInt();
            for (int j = 0; j < tables.length; j++) {
                tables[j] = this.tables[this.readShort()];
            }
            fonts[i] = new Font(version, tables);
        }
        return fonts;
    }

    /**
     * A length with 7 bits per byte.
     */
    private int readLength() throws IOException {
        int value = 0;
        for (int i = 0; i < 5; i++) {
            int next = this.in.readUnsignedByte();
            // Starting with zeros isn't allowed, and larger numbers wouldn't fit into an integer
            if (((i == 0) && (next == 0x80)) || ((value >>> 24) != 0)) break;
            value = (value << 7) | (next & 0x7F);
            if (next < 0x80) return value;
        }
        throw createException("broken length");
    }

    /**
     * A number with up to 16 bits, where small ones only need one byte. {@link GlyphRestorer} reads the same format from an array.
     */
    private int readShort() throws IOException {
        int code = this.in.readUnsignedByte();
        return switch (code) {
            case 253 -> this.in.readUnsignedShort();
            case 254 -> this.in.readUnsignedByte() + 506;
            case 255 -> this.in.readUnsignedByte() + 253;
            default -> code;
        };
    }

    // ---------------------------------------- Normal Font File ----------------------------------------

    private static int getDirectorySize(int tableCount) {
        return 12 + (tableCount * 16);
    }

    private byte @NotNull [] build(Font @NotNull [] fonts, boolean collection, byte @NotNull [] packed) throws IOException {
        long expectedSize = collection ? (12L + (fonts.length * 4L)) : 0L;
        for (Font font : fonts) {
            expectedSize += font.getDirectorySize();
        }
        int headerSize = (int) Math.min(expectedSize, this.maxSize);
        for (Woff2Table table : this.tables) {
            expectedSize += (table.getExpectedLength() + 3L) & ~3L;
        }
        FontWriter out = new FontWriter((int) Math.min(expectedSize, this.maxSize), this.maxSize);
        out.reserve(headerSize);
        out.position = headerSize;
        this.writeTables(fonts, packed, out);
        for (Woff2Table table : this.tables) {
            table.checksum = out.calculateChecksum(table.offset, table.length);
        }
        this.writeHeader(fonts, collection, out);
        return out.finish();
    }

    /**
     * The outlines come last, because only their size isn't known before.
     */
    private void writeTables(Font @NotNull [] fonts, byte @NotNull [] packed, @NotNull FontWriter out) throws IOException {
        for (Woff2Table table : this.tables) {
            if (table.transformed) continue;
            this.begin(table, table.packedLength, out);
            out.writeBytes(packed, table.packedOffset, table.packedLength);
            out.align();
            // The checksum of the whole file replaces it later
            if ((table.tag == Woff2Table.HEAD) && (table.length >= (CHECKSUM_ADJUSTMENT_OFFSET + 4))) out.setInt(table.offset + CHECKSUM_ADJUSTMENT_OFFSET, 0);
        }
        for (Font font : fonts) {
            Woff2Table glyf = font.find(Woff2Table.GLYF);
            Woff2Table loca = font.find(Woff2Table.LOCA);
            boolean transformed = (glyf != null) && glyf.transformed;
            if (transformed != ((loca != null) && loca.transformed)) throw createException("outlines without offsets");
            if (transformed && (glyf.partner == null) && (loca.partner == null)) {
                new GlyphRestorer(packed, glyf, loca, out).restore();
                glyf.partner = loca;
                loca.partner = glyf;
            } else if (transformed && ((glyf.partner != loca) || (loca.partner != glyf))) {
                // Fonts of a collection can only share both of them
                throw createException("outlines with the offsets of others");
            }
            Woff2Table hmtx = font.find(Woff2Table.HMTX);
            if ((hmtx == null) || !hmtx.transformed || (hmtx.offset != 0)) continue;
            Woff2Table hhea = font.find(Woff2Table.HHEA);
            Woff2Table head = font.find(Woff2Table.HEAD);
            if ((glyf == null) || (loca == null) || (hhea == null) || (head == null)) throw createException("widths without outlines");
            boolean longOffsets = transformed ? GlyphRestorer.hasLongOffsets(packed, glyf) : (out.getShort(head.offset + 50) != 0);
            this.restoreWidths(packed, hmtx, out.getShort(hhea.offset + 34) & 0xFFFF, glyf, loca, longOffsets, out);
        }
    }

    private void begin(@NotNull Woff2Table table, int length, @NotNull FontWriter out) throws IOException {
        out.reserve(length);
        table.offset = out.position;
        table.length = length;
    }

    /**
     * Restores the table with the width and the left edge of every glyph. The left edges are missing if they are the same as in the outlines.
     */
    private void restoreWidths(byte @NotNull [] packed, @NotNull Woff2Table hmtx, int widthCount, @NotNull Woff2Table glyf, @NotNull Woff2Table loca, boolean longOffsets, @NotNull FontWriter out) throws IOException {
        int flags = packed[hmtx.packedOffset];
        int glyphCount = (loca.length / (longOffsets ? 4 : 2)) - 1;
        // Bit 0 is for glyphs with a width of their own, and bit 1 for the ones after them that all have the last width
        if ((flags < 1) || (flags > 3) || (widthCount == 0) || (widthCount > glyphCount)) throw createException("broken widths");
        int storedEdges = (((flags & 1) == 0) ? widthCount : 0) + (((flags & 2) == 0) ? (glyphCount - widthCount) : 0);
        int widths = hmtx.packedOffset + 1;
        int edges = widths + (widthCount * 2);
        if (hmtx.packedLength != (1 + ((widthCount + storedEdges) * 2))) throw createException("broken widths");
        this.begin(hmtx, (glyphCount + widthCount) * 2, out);
        for (int glyph = 0; glyph < glyphCount; glyph++) {
            boolean ownWidth = glyph < widthCount;
            if (ownWidth) out.writeShort((short) ByteAccess.BIG_ENDIAN_SHORTS.get(packed, widths + (glyph * 2)));
            if ((flags & (ownWidth ? 1 : 2)) == 0) {
                out.writeShort((short) ByteAccess.BIG_ENDIAN_SHORTS.get(packed, edges));
                edges += 2;
                continue;
            }
            int start = longOffsets ? out.getInt(loca.offset + (glyph * 4)) : ((out.getShort(loca.offset + (glyph * 2)) & 0xFFFF) * 2);
            int end = longOffsets ? out.getInt(loca.offset + (glyph * 4) + 4) : ((out.getShort(loca.offset + (glyph * 2) + 2) & 0xFFFF) * 2);
            if ((start != end) && ((start < 0) || (start > (glyf.length - 4)))) throw createException("offsets behind the outlines");
            out.writeShort((start == end) ? 0 : out.getShort(glyf.offset + start + 2));
        }
        out.align();
    }

    private void writeHeader(Font @NotNull [] fonts, boolean collection, @NotNull FontWriter out) {
        int end = out.position;
        out.position = 0;
        if (collection) {
            out.writeInt(COLLECTION);
            out.writeInt(COLLECTION_VERSION);
            out.writeInt(fonts.length);
            int offset = 12 + (fonts.length * 4);
            for (Font font : fonts) {
                out.writeInt(offset);
                offset += font.getDirectorySize();
            }
        }
        for (Font font : fonts) {
            font.writeDirectory(out);
        }
        out.position = end;
        Woff2Table head = collection ? null : fonts[0].find(Woff2Table.HEAD);
        if ((head != null) && (head.length >= (CHECKSUM_ADJUSTMENT_OFFSET + 4))) out.setInt(head.offset + CHECKSUM_ADJUSTMENT_OFFSET, CHECKSUM_OF_FILES - out.calculateChecksum(0, end));
    }

    @NotNull
    static IOException createException(@NotNull String problem) {
        return new IOException("The WOFF2 font is broken: " + problem);
    }

    @NotNull
    static IOException createSizeException() {
        return new IOException("The WOFF2 font is too large");
    }

    /**
     * @param version tells which kind of outlines the font has
     */
    private record Font(int version, Woff2Table @NotNull [] tables) {

        @Nullable
        private Woff2Table find(int tag) {
            for (Woff2Table table : this.tables) {
                if (table.tag == tag) return table;
            }
            return null;
        }

        private int getDirectorySize() {
            return Woff2Reader.getDirectorySize(this.tables.length);
        }

        private void writeDirectory(@NotNull FontWriter out) {
            int count = this.tables.length;
            int powerOfTwo = Integer.highestOneBit(count);
            out.writeInt(this.version);
            out.writeShort(count);
            // Made for a binary search in the list
            out.writeShort(powerOfTwo * 16);
            out.writeShort(Integer.numberOfTrailingZeros(powerOfTwo) & 31);
            out.writeShort((count - powerOfTwo) * 16);
            Woff2Table[] sorted = this.tables.clone();
            Arrays.sort(sorted, (first, second) -> Integer.compareUnsigned(first.tag, second.tag));
            for (Woff2Table table : sorted) {
                out.writeInt(table.tag);
                out.writeInt(table.checksum);
                out.writeInt(table.offset);
                out.writeInt(table.length);
            }
        }

    }

}
