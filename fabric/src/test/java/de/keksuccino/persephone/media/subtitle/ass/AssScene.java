package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.ass.script.AssParser;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import org.jetbrains.annotations.NotNull;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.IntPredicate;

/**
 * Builds a small script and looks at the frames it gives. The script has 640x360 units, and so does the default screen in pixels. The default style is white text without a border or shadow, aligned to the top left, without margins.
 */
public final class AssScene {

    static final int WIDTH = 640;
    static final int HEIGHT = 360;
    static final SubtitleCanvas SCREEN = new SubtitleCanvas(WIDTH, HEIGHT, WIDTH, HEIGHT);
    static final int WHITE = 0xFFFFFFFF;
    /** 100 units wide and 50 high. */
    static final String BOX = "{\\p1}m 0 0 l 100 0 100 50 0 50{\\p0}";

    private final StringBuilder header = new StringBuilder("[Script Info]\nScriptType: v4.00+\nPlayResX: 640\nPlayResY: 360\nScaledBorderAndShadow: yes\n");
    private final StringBuilder styles = new StringBuilder("[V4+ Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n");
    private final StringBuilder events = new StringBuilder("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n");

    AssScene() {
        this.style("Default", 1, 0, 0, 7, 0);
    }

    @NotNull
    AssScene header(@NotNull String line) {
        this.header.append(line).append('\n');
        return this;
    }

    /**
     * Text is white, before it gets sung it's red, borders are green, and shadows are blue.
     */
    @NotNull
    AssScene style(@NotNull String name, int borderStyle, int border, int shadow, int alignment, int margin) {
        this.styles.append("Style: ").append(name).append(",Noto Sans,40,&H00FFFFFF,&H000000FF,&H0000FF00,&H00FF0000,0,0,0,0,100,100,0,0,").append(borderStyle).append(',').append(border).append(',').append(shadow).append(',').append(alignment).append(',').append(margin).append(',').append(margin).append(',').append(margin).append(",1\n");
        return this;
    }

    /**
     * Adds an event that is visible from 0 to 10 seconds.
     */
    @NotNull
    AssScene event(@NotNull String text) {
        return this.event(0, 0, 10000, text);
    }

    @NotNull
    AssScene event(int layer, long start, long end, @NotNull String text) {
        return this.event(layer, start, end, "Default", "", text);
    }

    @NotNull
    AssScene event(int layer, long start, long end, @NotNull String style, @NotNull String effect, @NotNull String text) {
        this.events.append("Dialogue: ").append(layer).append(',').append(formatTime(start)).append(',').append(formatTime(end)).append(',').append(style).append(",,0,0,0,").append(effect).append(',').append(text).append('\n');
        return this;
    }

    @NotNull
    private static String formatTime(long millis) {
        return (millis / 3600000) + ":" + ((millis / 60000) % 60) + ":" + ((millis / 1000) % 60) + "." + String.format("%02d", (millis % 1000) / 10);
    }

    @NotNull
    AssRenderer createRenderer() {
        byte[] script = (this.header + "\n" + this.styles + "\n" + this.events).getBytes(StandardCharsets.UTF_8);
        return new AssRenderer(AssParser.parse(script), new SubtitleFonts(false));
    }

    /**
     * Draws a single frame.
     */
    @NotNull
    Frame render(long millis) {
        return this.render(millis, SCREEN);
    }

    @NotNull
    Frame render(long millis, @NotNull SubtitleCanvas screen) {
        AssRenderer renderer = this.createRenderer();
        Frame frame = Frame.of(renderer, millis, screen);
        renderer.close();
        return frame;
    }

    /**
     * A finished frame.
     *
     * @param pixels Alpha in the highest byte, then blue, green and red.
     */
    public record Frame(int width, int height, int @NotNull [] pixels) {

        @NotNull
        public static Frame of(@NotNull AssRenderer renderer, long millis, @NotNull SubtitleCanvas screen) {
            return of(renderer.render(millis * 1000000L, screen), screen);
        }

        @NotNull
        public static Frame of(@NotNull List<SubtitleImage> images, @NotNull SubtitleCanvas screen) {
            int[] pixels = new int[screen.width() * screen.height()];
            for (SubtitleImage image : images) {
                for (int y = 0; y < image.height(); y++) {
                    System.arraycopy(image.pixels(), y * image.width(), pixels, ((image.y() + y) * screen.width()) + image.x(), image.width());
                }
            }
            return new Frame(screen.width(), screen.height(), pixels);
        }

        public int get(int x, int y) {
            return this.pixels[(y * this.width) + x];
        }

        public int getAlpha(int x, int y) {
            return this.get(x, y) >>> 24;
        }

        /**
         * The box around everything that is at least half visible.
         */
        @NotNull
        public Box getBox() {
            return this.getBox(pixel -> (pixel >>> 24) >= 128);
        }

        /**
         * The box around all pixels with one color.
         */
        @NotNull
        public Box getBox(int color) {
            return this.getBox(pixel -> pixel == color);
        }

        /**
         * Like {@link #getBox()}, but only for some of the rows.
         */
        @NotNull
        public Box getBoxBetween(int top, int bottom) {
            int[] rows = new int[this.pixels.length];
            System.arraycopy(this.pixels, top * this.width, rows, top * this.width, (bottom - top) * this.width);
            return new Frame(this.width, this.height, rows).getBox();
        }

        @NotNull
        public Box getBox(@NotNull IntPredicate filter) {
            int left = this.width;
            int top = this.height;
            int right = 0;
            int bottom = 0;
            for (int i = 0; i < this.pixels.length; i++) {
                if (!filter.test(this.pixels[i])) continue;
                left = Math.min(left, i % this.width);
                right = Math.max(right, (i % this.width) + 1);
                top = Math.min(top, i / this.width);
                bottom = Math.max(bottom, (i / this.width) + 1);
            }
            return (left < right) ? new Box(left, top, right, bottom) : Box.EMPTY;
        }

        public boolean isEmpty() {
            return this.getBox(pixel -> pixel != 0).equals(Box.EMPTY);
        }

        /**
         * How many rows of the frame start a new block of rows with something in them, which is the number of lines for text without letters like "i" and "g".
         */
        public int countLines() {
            int lines = 0;
            boolean before = false;
            for (int y = 0; y < this.height; y++) {
                boolean visible = false;
                for (int x = 0; x < this.width; x++) visible |= this.getAlpha(x, y) >= 128;
                if (visible && !before) lines++;
                before = visible;
            }
            return lines;
        }

    }

    /**
     * Right and bottom aren't included.
     */
    public record Box(int left, int top, int right, int bottom) {

        public static final Box EMPTY = new Box(0, 0, 0, 0);

        public int width() {
            return this.right - this.left;
        }

        public int height() {
            return this.bottom - this.top;
        }

    }

}
