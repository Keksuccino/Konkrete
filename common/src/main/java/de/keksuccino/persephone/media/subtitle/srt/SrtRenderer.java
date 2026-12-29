package de.keksuccino.persephone.media.subtitle.srt;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Draws an SRT track of a video file. Its packets become a part of a script, and everything else is up to the renderer for scripts. SRT files don't need this, because they get turned into a script completely.
 *
 * @param script Made by the parser.
 * @param renderer Draws the script.
 */
public record SrtRenderer(@NotNull SrtParser parser, @NotNull AssScript script, @NotNull SubtitleRenderer renderer) implements SubtitleRenderer {

    @Override
    public void add(byte @NotNull [] data, int offset, int size, long time, long duration) {
        this.parser.addPacket(this.script, data, offset, size, Math.floorDiv(time + 500_000L, 1_000_000L), Math.floorDiv(duration + 500_000L, 1_000_000L));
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
