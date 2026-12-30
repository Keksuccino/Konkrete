package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import de.keksuccino.persephone.media.video.vpx.RandomData;
import org.jetbrains.annotations.NotNull;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Creates valid VP9 videos that use everything that the format has, also the things that no encoder uses. The uncompressed headers have random values, and the compressed headers and tiles
 * consist of random bytes, see {@link RandomData}. The same seed always gives the same video.<br><br>
 *
 * Two things that aren't allowed can still happen, because they depend on the random blocks: motion vectors that are too long, and blocks smaller than 8x8 in a segment that skips everything.
 * Decoders can also give different results when huge coefficients overflow the transforms. So seeds are only useful for tests after another decoder confirmed the pictures.
 */
public final class RandomVp9Stream {

    private static final int REFERENCE_SLOTS = 8;
    private static final int SYNC_CODE = 0x498342;
    private static final int CS_RGB = 7;

    private final Random random;
    private final PixelFormat format;
    /** The profiles 1 and 3 have everything except for 4:2:0, and the profiles 2 and 3 have more than 8 bits. */
    private final int profile;
    private final int[] slotWidths = new int[REFERENCE_SLOTS];
    private final int[] slotHeights = new int[REFERENCE_SLOTS];
    /** The average amount of random data, in 16ths of a byte per 8x8 block. */
    private final int density;
    /** How often the size changes without a key frame, in percent. */
    private final int sizeChanges;
    private final int maxQuantizer;
    private int width;
    private int height;

    private RandomVp9Stream(long seed, PixelFormat format) {
        this.random = new Random(seed);
        this.format = format;
        this.profile = ((format.bitDepth() > 8) ? 2 : 0) | (((format.chromaShiftX() & format.chromaShiftY()) != 0) ? 0 : 1);
        this.density = 2 << this.random.nextInt(9);
        this.sizeChanges = this.chance(30) ? 40 : 0;
        this.maxQuantizer = this.chance(80) ? 60 : 255;
        switch (this.random.nextInt(8)) {
            case 0 -> this.setSize(1 + this.random.nextInt(16), 1 + this.random.nextInt(16));
            // Several tile columns need a width of at least 512
            case 1 -> this.setSize(500 + this.random.nextInt(600), 1 + this.random.nextInt(140));
            case 2 -> this.setSize(1 + this.random.nextInt(70), 200 + this.random.nextInt(200));
            default -> this.setSize(1 + this.random.nextInt(200), 1 + this.random.nextInt(200));
        }
    }

    /**
     * Creates a video with 8-bit 4:2:0 pixels, see {@link #create(long, PixelFormat)}.
     */
    @NotNull
    public static List<byte[]> create(long seed) {
        return create(seed, PixelFormat.YUV_420_8);
    }

    /**
     * @return The data of the packets. Each of them has one picture, except for the first one sometimes. With 4:2:2 and 4:4:0, most of the videos are broken, because these formats don't allow all
     * block sizes.
     */
    @NotNull
    public static List<byte[]> create(long seed, @NotNull PixelFormat format) {
        RandomVp9Stream stream = new RandomVp9Stream(seed, format);
        List<byte[]> packets = new ArrayList<>();
        packets.add(stream.toPacket(List.of(stream.createFrame(true, stream.chance(90)))));
        for (int i = stream.random.nextInt(8); i >= 0; i--) packets.add(stream.createPacket());
        return packets;
    }

    private void setSize(int width, int height) {
        this.width = width;
        this.height = height;
    }

    private boolean chance(int percent) {
        return this.random.nextInt(100) < percent;
    }

    /** Hidden frames and the shown one after them share a packet. */
    private byte[] createPacket() {
        List<byte[]> frames = new ArrayList<>();
        while (this.chance(25) && (frames.size() < 7)) frames.add(this.createFrame(false, false));
        frames.add(this.chance(8) ? this.showExistingFrame() : this.createFrame(this.chance(4), true));
        return this.toPacket(frames);
    }

    /** Annex B. The index tells where the frames end, because decoders can't know how much of the random data belongs to them. */
    private byte[] toPacket(List<byte[]> frames) {
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        frames.forEach(packet::writeBytes);
        // The size of every frame has 4 bytes
        int marker = 0xC0 | (3 << 3) | (frames.size() - 1);
        packet.write(marker);
        for (byte[] frame : frames) {
            for (int shift = 0; shift < 32; shift += 8) packet.write(frame.length >> shift);
        }
        packet.write(marker);
        return packet.toByteArray();
    }

    private byte[] showExistingFrame() {
        return this.startHeader().write(true).write(this.random.nextInt(REFERENCE_SLOTS), 3).toBytes();
    }

    /** The frame marker and the profile. */
    private BitWriter startHeader() {
        BitWriter header = new BitWriter().write(2, 2).write(this.profile & 1, 1).write(this.profile >> 1, 1);
        // reserved_zero
        return (this.profile == 3) ? header.write(false) : header;
    }

    /** Any color space and any range (color_config). RGB is only allowed for 4:4:4. */
    private void writeColors(BitWriter header) {
        if (this.profile >= 2) header.write(this.format.bitDepth() == 12);
        boolean full = (this.format.chromaShiftX() | this.format.chromaShiftY()) == 0;
        int colorSpace = this.random.nextInt(full ? 8 : 7);
        header.write(colorSpace, 3);
        if (colorSpace != CS_RGB) header.write(this.random.nextBoolean());
        if ((this.profile & 1) == 0) return;
        if (colorSpace != CS_RGB) header.write(this.format.chromaShiftX(), 1).write(this.format.chromaShiftY(), 1);
        // reserved_zero
        header.write(false);
    }

    private byte[] createFrame(boolean key, boolean shown) {
        boolean errorResilient = this.chance(15);
        BitWriter header = this.startHeader().write(false).write(!key).write(shown).write(errorResilient);
        int refreshFrameFlags = key ? 0xFF : this.random.nextInt(256);
        boolean intraOnly = !key && !shown && this.chance(30);
        if (key) {
            header.write(SYNC_CODE, 24);
            this.writeColors(header);
            this.writeNewSize(header);
        } else {
            if (!shown) header.write(intraOnly);
            // reset_frame_context
            if (!errorResilient) header.write(this.random.nextInt(4), 2);
            if (intraOnly) {
                header.write(SYNC_CODE, 24);
                if (this.profile > 0) this.writeColors(header);
            }
            header.write(refreshFrameFlags, 8);
            if (intraOnly) {
                this.writeNewSize(header);
            } else {
                this.writeReferences(header);
            }
        }
        for (int i = 0; i < REFERENCE_SLOTS; i++) {
            if (((refreshFrameFlags >> i) & 1) == 0) continue;
            this.slotWidths[i] = this.width;
            this.slotHeights[i] = this.height;
        }
        // refresh_frame_context and frame_parallel_decoding_mode, and then frame_context_idx
        if (!errorResilient) header.write(this.random.nextInt(4), 2);
        // Intra-only frames always use the first context, no matter what this says
        header.write((intraOnly && !this.chance(25)) ? 0 : this.random.nextInt(4), 2);
        this.writeLoopFilter(header);
        this.writeQuantizers(header);
        this.writeSegmentation(header);
        int columnsLog2 = this.writeTileColumns(header);
        int rowsLog2 = Math.max(0, this.random.nextInt(6) - 3);
        header.write(rowsLog2 > 0);
        if (rowsLog2 > 0) header.write(rowsLog2 - 1, 1);
        byte[] compressedHeader = this.createBoolData(1 + this.random.nextInt(80), 50);
        header.write(compressedHeader.length, 16);
        ByteArrayOutputStream frame = new ByteArrayOutputStream();
        frame.writeBytes(header.toBytes());
        frame.writeBytes(compressedHeader);
        this.writeTiles(frame, columnsLog2, rowsLog2);
        return frame.toByteArray();
    }

    // Uncompressed header (section 6.2)

    private void writeNewSize(BitWriter header) {
        if (this.chance(this.sizeChanges)) this.setSize(1 + this.random.nextInt(200), 1 + this.random.nextInt(200));
        header.write(this.width - 1, 16).write(this.height - 1, 16);
        this.writeRenderSize(header);
    }

    /** The recommended size for showing the picture, it changes nothing for the decoder. */
    private void writeRenderSize(BitWriter header) {
        boolean different = this.chance(10);
        header.write(different);
        if (different) header.write(this.random.nextInt(1 << 16), 16).write(this.random.nextInt(1 << 16), 16);
    }

    private void writeReferences(BitWriter header) {
        int base = this.random.nextInt(REFERENCE_SLOTS);
        if (this.chance(this.sizeChanges)) this.setSize(this.scale(this.slotWidths[base]), this.scale(this.slotHeights[base]));
        if (!this.canReference(base)) this.setSize(this.slotWidths[base], this.slotHeights[base]);
        int[] slots = new int[3];
        for (int i = 0; i < 3; i++) {
            slots[i] = this.random.nextInt(REFERENCE_SLOTS);
            if (!this.canReference(slots[i])) slots[i] = base;
            // The slot and the sign bias
            header.write(slots[i], 3).write(this.random.nextBoolean());
        }
        boolean found = false;
        for (int i = 0; (i < 3) && !found; i++) {
            found = (this.slotWidths[slots[i]] == this.width) && (this.slotHeights[slots[i]] == this.height) && this.chance(90);
            header.write(found);
        }
        if (!found) header.write(this.width - 1, 16).write(this.height - 1, 16);
        this.writeRenderSize(header);
        header.write(this.random.nextBoolean());
        boolean switchable = this.random.nextBoolean();
        header.write(switchable);
        if (!switchable) header.write(this.random.nextInt(4), 2);
    }

    /** Frames can be half as large as their references, and up to 16 times larger. */
    private int scale(int size) {
        int min = (size + 1) >> 1;
        int max = Math.min(size * (this.chance(80) ? 2 : 16), Math.max(size, 300));
        return min + this.random.nextInt(max - min + 1);
    }

    private boolean canReference(int slot) {
        int width = this.slotWidths[slot];
        int height = this.slotHeights[slot];
        return ((2 * this.width) >= width) && ((2 * this.height) >= height) && (this.width <= (16 * width)) && (this.height <= (16 * height));
    }

    private void writeLoopFilter(BitWriter header) {
        header.write(this.chance(85) ? this.random.nextInt(64) : 0, 6);
        header.write(this.random.nextBoolean() ? this.random.nextInt(8) : 0, 3);
        boolean deltas = this.chance(70);
        header.write(deltas);
        if (!deltas) return;
        boolean update = this.random.nextBoolean();
        header.write(update);
        // 4 reference frames and 2 modes
        for (int i = 0; update && (i < 6); i++) this.writeOptional(header, 40, 63, 6);
    }

    private void writeQuantizers(BitWriter header) {
        header.write(this.chance(90) ? this.random.nextInt(this.maxQuantizer + 1) : 0, 8);
        boolean deltas = this.chance(20);
        for (int i = 0; i < 3; i++) this.writeOptional(header, deltas ? 60 : 0, 15, 4);
    }

    private void writeSegmentation(BitWriter header) {
        boolean enabled = this.chance(35);
        header.write(enabled);
        if (!enabled) return;
        boolean updateMap = this.chance(70);
        header.write(updateMap);
        if (updateMap) {
            this.writeProbabilities(header, 7);
            boolean temporalUpdate = this.random.nextBoolean();
            header.write(temporalUpdate);
            if (temporalUpdate) this.writeProbabilities(header, 3);
        }
        boolean updateData = this.chance(70);
        header.write(updateData);
        if (!updateData) return;
        boolean absolute = this.random.nextBoolean();
        header.write(absolute);
        boolean canSkip = this.chance(10);
        for (int i = 0; i < 8; i++) {
            this.writeOptional(header, 40, absolute ? this.maxQuantizer : 60, 8);
            this.writeOptional(header, 40, 63, 6);
            boolean reference = this.chance(15);
            header.write(reference);
            if (reference) header.write(this.random.nextInt(4), 2);
            header.write(canSkip && this.chance(30));
        }
    }

    private void writeProbabilities(BitWriter header, int count) {
        for (int i = 0; i < count; i++) {
            boolean coded = this.chance(80);
            header.write(coded);
            if (coded) header.write(this.random.nextInt(256), 8);
        }
    }

    /** Writes a flag that tells if there is a value, then the absolute value and the sign. */
    private void writeOptional(BitWriter header, int percent, int limit, int bits) {
        boolean coded = this.chance(percent);
        header.write(coded);
        if (coded) header.write(this.random.nextInt(limit + 1), bits).write(this.random.nextBoolean());
    }

    /**
     * @return tile_cols_log2
     */
    private int writeTileColumns(BitWriter header) {
        int superblocks = (this.width + 63) >> 6;
        // A tile is at least 4 superblocks wide. The largest width of 64 superblocks doesn't matter for these small pictures.
        int log2 = 0;
        while ((superblocks >> (log2 + 1)) >= 4) {
            boolean increment = this.chance(75);
            header.write(increment);
            if (!increment) break;
            log2++;
        }
        return log2;
    }

    // Arithmetic coded data

    private void writeTiles(ByteArrayOutputStream frame, int columnsLog2, int rowsLog2) {
        int tiles = 1 << (columnsLog2 + rowsLog2);
        for (int i = 0; i < tiles; i++) {
            int blocks = this.tileSize(i & ((1 << columnsLog2) - 1), columnsLog2, this.width) * this.tileSize(i >> columnsLog2, rowsLog2, this.height);
            byte[] data = this.createBoolData(1 + this.random.nextInt(1 + ((blocks * this.density) >> 3)), 4 * blocks);
            for (int shift = 24; (i < (tiles - 1)) && (shift >= 0); shift -= 8) frame.write(data.length >> shift);
            frame.writeBytes(data);
        }
    }

    /** The width or height of a tile in units of 8 pixels, rounded up to superblocks. There can be tiles without any blocks. */
    private int tileSize(int index, int log2, int pixels) {
        int superblocks = (pixels + 63) >> 6;
        return 8 * ((((index + 1) * superblocks) >> log2) - ((index * superblocks) >> log2));
    }

    private byte[] createBoolData(int size, int zeros) {
        byte[] data = RandomData.create(this.random, size, zeros);
        // The marker bit has to be 0
        data[0] &= 0x7F;
        return data;
    }

}
