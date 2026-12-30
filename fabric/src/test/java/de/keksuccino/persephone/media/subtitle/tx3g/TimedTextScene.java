package de.keksuccino.persephone.media.subtitle.tx3g;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderers;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Builds a Timed Text track and looks at the frames it gives. The video and the screen have 640x360 pixels, and times are milliseconds everywhere.
 */
final class TimedTextScene {

    static final int WIDTH = 640;
    static final int HEIGHT = 360;
    static final SubtitleCanvas SCREEN = new SubtitleCanvas(WIDTH, HEIGHT, WIDTH, HEIGHT);
    static final TextRegion WHOLE_VIDEO = region(0, 0, WIDTH, HEIGHT);
    static final TextBox NO_BOX = new TextBox(0, 0, 0, 0);
    static final int WHITE = 0xFFFFFFFF;

    private final TextRegion region;
    private final List<TimedTextSetup.Entry> entries = new ArrayList<>();
    private final List<Packet> packets = new ArrayList<>();
    private SubtitleOptions options = SubtitleOptions.DEFAULT.withSystemFonts(false);

    private record Packet(byte[] data, long time, long duration) {
    }

    TimedTextScene(@NotNull TextRegion region) {
        this.region = region;
    }

    @NotNull
    static TextRegion region(double x, double y, double width, double height) {
        return new TextRegion(x, y, 1.0, 1.0, width, height, WIDTH, HEIGHT);
    }

    @NotNull
    TimedTextScene options(@NotNull SubtitleOptions options) {
        this.options = options.withSystemFonts(false);
        return this;
    }

    /**
     * Adds a sample entry. The first one has the number 0.
     *
     * @param background 0xRRGGBBAA, like the color.
     * @param fonts The first one has the number 1, which is also the default font.
     */
    @NotNull
    TimedTextScene entry(int flags, int horizontal, int vertical, int background, @NotNull TextBox box, int size, int color, @NotNull String... fonts) {
        byte[][] names = new byte[fonts.length][];
        for (int i = 0; i < fonts.length; i++) names[i] = join(shorts(i + 1), new byte[] {(byte) text(fonts[i]).length}, text(fonts[i]));
        byte[] fields = join(new byte[8], ints(flags), new byte[] {(byte) horizontal, (byte) vertical}, ints(background), box(box), style(0, 0, 1, 0, size, color));
        this.entries.add(new TimedTextSetup.Entry(false, join(fields, box("ftab", shorts(fonts.length), join(names)))));
        return this;
    }

    @NotNull
    TimedTextScene quickTimeEntry(byte @NotNull [] data) {
        this.entries.add(new TimedTextSetup.Entry(true, data));
        return this;
    }

    /**
     * Adds a sample for the first entry that is visible from 0 to 10 seconds.
     */
    @NotNull
    TimedTextScene sample(@NotNull String text, @NotNull byte[]... boxes) {
        return this.sample(0, 0, 0L, 10000L, createSample(text, boxes));
    }

    @NotNull
    TimedTextScene sample(int entry, int skipped, long time, long duration, byte @NotNull [] sample) {
        this.packets.add(new Packet(TimedTextPacket.create(entry, skipped, sample), time, duration));
        return this;
    }

    static byte @NotNull [] createSample(@NotNull String text, @NotNull byte[]... boxes) {
        return join(shorts(text(text).length), text(text), join(boxes));
    }

    byte @NotNull [] createSetup() {
        return new TimedTextSetup(this.region, 1000L, this.entries).toBytes();
    }

    @NotNull
    SubtitleRenderer createRenderer() {
        TrackInfo track = new TrackInfo(1L, TrackType.SUBTITLES, "", null, null, Set.of(), null);
        SubtitleRenderer renderer = SubtitleRenderers.create(new SubtitleTrackInfo(track, SubtitleFormat.TX3G, this.createSetup()), List.of(), this.options);
        for (Packet packet : this.packets) renderer.add(packet.data, 0, packet.data.length, packet.time * 1000000L, packet.duration * 1000000L);
        return renderer;
    }

    /**
     * Draws a single frame.
     */
    @NotNull
    Frame render(long millis) {
        SubtitleRenderer renderer = this.createRenderer();
        Frame frame = Frame.of(renderer.render(millis * 1000000L, SCREEN), SCREEN);
        renderer.close();
        return frame;
    }

    /**
     * A record for the "styl" box.
     */
    static byte @NotNull [] style(int start, int end, int font, int face, int size, int color) {
        return join(shorts(start, end, font), new byte[] {(byte) face, (byte) size}, ints(color));
    }

    static byte @NotNull [] styles(@NotNull byte[]... records) {
        return box("styl", shorts(records.length), join(records));
    }

    /**
     * The fields of a box in a file.
     */
    static byte @NotNull [] box(@NotNull TextBox box) {
        return shorts(box.top(), box.left(), box.bottom(), box.right());
    }

    static byte @NotNull [] box(@NotNull String type, @NotNull byte[]... content) {
        byte[] data = join(content);
        return join(ints(data.length + 8), text(type), data);
    }

    static byte @NotNull [] shorts(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * Short.BYTES);
        for (int value : values) buffer.putShort((short) value);
        return buffer.array();
    }

    static byte @NotNull [] ints(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * Integer.BYTES);
        for (int value : values) buffer.putInt(value);
        return buffer.array();
    }

    static byte @NotNull [] text(@NotNull String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    static byte @NotNull [] join(@NotNull byte[]... parts) {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        for (byte[] part : parts) result.writeBytes(part);
        return result.toByteArray();
    }

}
