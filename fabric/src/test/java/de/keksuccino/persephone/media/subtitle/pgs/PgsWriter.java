package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import org.jetbrains.annotations.NotNull;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * Builds a display set segment by segment, as a packet of a video file or as a part of a ".sup" file.
 */
final class PgsWriter {

    static final int NORMAL = 0x00;
    static final int ACQUISITION_POINT = 0x40;
    static final int EPOCH_START = 0x80;
    static final int EPOCH_CONTINUE = 0xC0;

    /** Y, Cr, Cb and alpha. */
    static final int WHITE = 0xEB8080FF;
    static final int BLACK = 0x108080FF;

    private final ByteArrayOutputStream packet = new ByteArrayOutputStream();
    private final ByteArrayOutputStream file = new ByteArrayOutputStream();
    private final long millis;

    PgsWriter(long millis) {
        this.millis = millis;
    }

    /**
     * A display set with one image that is a rectangle with a single color. Its color has the number 1.
     */
    @NotNull
    static PgsWriter rectangle(long millis, int state, int x, int y, int width, int height, int color) {
        return new PgsWriter(millis).composition(1920, 1080, state, 0, image(0, x, y)).palette(0, 1, color).object(0, width, height, rows(width, height, 1)).end();
    }

    /**
     * An empty display set, which clears the screen.
     */
    @NotNull
    static PgsWriter clear(long millis) {
        return new PgsWriter(millis).composition(1920, 1080, NORMAL, 0).end();
    }

    /**
     * An element of a composition.
     */
    static int @NotNull [] image(int object, int x, int y) {
        return new int[] {object >> 8, object, 0, 0, x >> 8, x, y >> 8, y};
    }

    static int @NotNull [] forcedImage(int object, int x, int y) {
        int[] element = image(object, x, y);
        element[3] = 0x40;
        return element;
    }

    static int @NotNull [] croppedImage(int object, int x, int y, int cropX, int cropY, int cropWidth, int cropHeight) {
        int[] element = Arrays.copyOf(image(object, x, y), 16);
        element[3] = 0x80;
        int[] crop = {cropX, cropY, cropWidth, cropHeight};
        for (int i = 0; i < 4; i++) {
            element[8 + i * 2] = crop[i] >> 8;
            element[9 + i * 2] = crop[i];
        }
        return element;
    }

    @NotNull
    PgsWriter composition(int width, int height, int state, int palette, int @NotNull [] @NotNull ... elements) {
        return this.numberedComposition(0, width, height, state, palette, elements);
    }

    @NotNull
    PgsWriter numberedComposition(int number, int width, int height, int state, int palette, int @NotNull [] @NotNull ... elements) {
        ByteArrayOutputStream content = bytes(width >> 8, width, height >> 8, height, 0x10, number >> 8, number, state, 0, palette, elements.length);
        for (int[] element : elements) content.writeBytes(bytes(element).toByteArray());
        return this.segment(0x16, content.toByteArray());
    }

    /**
     * Defines the colors from a number on.
     */
    @NotNull
    PgsWriter palette(int id, int firstEntry, int @NotNull ... colors) {
        ByteArrayOutputStream content = bytes(id, 0);
        for (int i = 0; i < colors.length; i++) content.writeBytes(bytes(firstEntry + i, colors[i] >> 24, colors[i] >> 16, colors[i] >> 8, colors[i]).toByteArray());
        return this.segment(0x14, content.toByteArray());
    }

    @NotNull
    PgsWriter object(int id, int width, int height, byte @NotNull [] rows) {
        return this.object(id, width, height, rows, rows.length);
    }

    /**
     * An object that is split into segments with a limited size.
     */
    @NotNull
    PgsWriter object(int id, int width, int height, byte @NotNull [] rows, int maxSize) {
        for (int offset = 0; offset == 0 || offset < rows.length; offset += maxSize) {
            int end = Math.min(rows.length, offset + maxSize);
            ByteArrayOutputStream content = bytes(id >> 8, id, 0, ((offset == 0) ? 0x80 : 0) | ((end == rows.length) ? 0x40 : 0));
            int length = rows.length + 4;
            if (offset == 0) content.writeBytes(bytes(length >> 16, length >> 8, length, width >> 8, width, height >> 8, height).toByteArray());
            content.write(rows, offset, end - offset);
            this.segment(0x15, content.toByteArray());
        }
        return this;
    }

    @NotNull
    PgsWriter end() {
        return this.segment(0x80, new byte[0]);
    }

    private PgsWriter segment(int type, byte[] content) {
        long ticks = this.millis * 90;
        byte[] head = bytes(type, content.length >> 8, content.length).toByteArray();
        this.file.writeBytes(bytes('P', 'G', (int) (ticks >> 24), (int) (ticks >> 16), (int) (ticks >> 8), (int) ticks, 0, 0, 0, 0).toByteArray());
        this.file.writeBytes(head);
        this.file.writeBytes(content);
        this.packet.writeBytes(head);
        this.packet.writeBytes(content);
        return this;
    }

    @NotNull
    static ByteArrayOutputStream bytes(int @NotNull ... values) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int value : values) bytes.write(value);
        return bytes;
    }

    /**
     * Compressed rows with a single color.
     */
    static byte @NotNull [] rows(int width, int height, int color) {
        byte[] row = bytes(0, 0xC0 | (width >> 8), width, color, 0, 0).toByteArray();
        ByteArrayOutputStream rows = new ByteArrayOutputStream();
        for (int i = 0; i < height; i++) rows.writeBytes(row);
        return rows.toByteArray();
    }

    /**
     * Compresses the pixels of an image.
     */
    static byte @NotNull [] rows(byte @NotNull [] pixels, int width) {
        ByteArrayOutputStream rows = new ByteArrayOutputStream();
        for (int start = 0; start < pixels.length; start += width) {
            for (int x = start; x < start + width; x++) rows.writeBytes((pixels[x] != 0) ? new byte[] {pixels[x]} : new byte[] {0, 1});
            rows.writeBytes(new byte[2]);
        }
        return rows.toByteArray();
    }

    /**
     * The segments without the heads of a file.
     */
    byte @NotNull [] toPacket() {
        return this.packet.toByteArray();
    }

    /**
     * The segments like they are in a ".sup" file.
     */
    byte @NotNull [] toFile() {
        return this.file.toByteArray();
    }

    void addTo(@NotNull SubtitleRenderer renderer) {
        byte[] data = this.toPacket();
        renderer.add(data, 0, data.length, this.millis * 1_000_000L, 0);
    }

}
