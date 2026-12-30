package de.keksuccino.persephone.media.subtitle.tx3g;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Draws a Timed Text track. Its packets become a part of a script, and everything else is up to the renderer for scripts.
 *
 * @param renderer Draws the script of the converter.
 */
public record TimedTextRenderer(@NotNull TimedTextConverter converter, @NotNull SubtitleRenderer renderer) implements SubtitleRenderer {

    private static final long NANOS_PER_MILLI = 1_000_000L;

    @Override
    public void add(byte @NotNull [] data, int offset, int size, long time, long duration) {
        long start = toMillis(time);
        // Rounding the end and not the duration avoids gaps between two samples without a pause
        this.converter.add(data, offset, size, start, (duration > 0L) ? Math.max(1L, toMillis(time + duration) - start) : 0L);
    }

    private static long toMillis(long nanos) {
        return Math.floorDiv(nanos + (NANOS_PER_MILLI / 2L), NANOS_PER_MILLI);
    }

    @Override
    @NotNull
    public List<SubtitleImage> render(long time, @NotNull SubtitleCanvas canvas) {
        return this.renderer.render(time, canvas);
    }

    @Override
    public long getUnchangedUntil(long time) {
        return this.renderer.getUnchangedUntil(time);
    }

    @Override
    public void close() {
        this.renderer.close();
    }

}
