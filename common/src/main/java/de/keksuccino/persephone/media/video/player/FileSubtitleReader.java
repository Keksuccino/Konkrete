package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.video.container.Packet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Subtitles from a separate file. All of them are in the renderer from the start, so there is nothing to read.
 */
record FileSubtitleReader(@NotNull SubtitleRenderer renderer) implements SubtitleReader {

    @Override
    @NotNull
    public SubtitleRenderer getRenderer() {
        return this.renderer;
    }

    @Override
    @Nullable
    public Packet read() {
        return null;
    }

    @Override
    public void seek(long time) {
    }

    @Override
    public void close() {
        this.renderer.close();
    }

}
