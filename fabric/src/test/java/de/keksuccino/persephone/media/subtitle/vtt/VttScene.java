package de.keksuccino.persephone.media.subtitle.vtt;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;

/**
 * Builds a small file and looks at the frames it gives. On the default screen, a pixel of a style sheet is a pixel of the screen, the font has a size of 36 pixels, and a line is 49 pixels high.
 */
public final class VttScene {

    public static final SubtitleCanvas SCREEN = new SubtitleCanvas(1280, 720, 1280, 720);
    public static final int LINE = 49;
    /** The colors of pixels, where blue comes before green and red. */
    public static final int WHITE = 0xFFFFFFFF;
    public static final int RED = 0xFF0000FF;
    public static final int LIME = 0xFF00FF00;
    public static final int BLUE = 0xFFFF0000;
    /** The box behind the text. */
    public static final int BOX = 0xCC000000;

    private final StringBuilder text = new StringBuilder("WEBVTT\n\n");
    @Nullable
    private SubtitleStyle style;

    @NotNull
    public VttScene css(@NotNull String css) {
        this.text.append("STYLE\n").append(css).append("\n\n");
        return this;
    }

    @NotNull
    public VttScene region(@NotNull String settings) {
        this.text.append("REGION\n").append(settings).append("\n\n");
        return this;
    }

    /**
     * Adds a cue that is visible from 0 to 10 seconds.
     */
    @NotNull
    public VttScene cue(@NotNull String settings, @NotNull String text) {
        return this.cue(0, 10000, settings, text);
    }

    @NotNull
    public VttScene cue(int start, int end, @NotNull String settings, @NotNull String text) {
        this.text.append(formatTime(start)).append(" --> ").append(formatTime(end)).append(' ').append(settings).append('\n').append(text).append("\n\n");
        return this;
    }

    @NotNull
    private static String formatTime(int millis) {
        return String.format("%02d:%02d.%03d", millis / 60000, (millis / 1000) % 60, millis % 1000);
    }

    /**
     * Sets the look that the user wants.
     */
    @NotNull
    public VttScene style(@NotNull SubtitleStyle style) {
        this.style = style;
        return this;
    }

    @NotNull
    public VttRenderer createRenderer() {
        return new VttRenderer(VttFile.parse(this.text.toString().getBytes(StandardCharsets.UTF_8), null), new SubtitleFonts(false), this.style);
    }

    /**
     * Draws a single frame.
     */
    @NotNull
    public Frame render(long millis) {
        VttRenderer renderer = this.createRenderer();
        Frame frame = render(renderer, millis);
        renderer.close();
        return frame;
    }

    @NotNull
    public static Frame render(@NotNull VttRenderer renderer, long millis) {
        return Frame.of(renderer.render(millis * 1000000L, SCREEN), SCREEN);
    }

}
