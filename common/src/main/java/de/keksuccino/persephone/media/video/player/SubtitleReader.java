package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.video.container.Packet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;

/**
 * Subtitles that somebody opened. Only used by one thread. {@link #read()} and {@link #seek(long)} throw a {@link PacketReader.CancelledException} if something isn't downloaded yet and there is something else to do. The position
 * stays the same then.
 */
interface SubtitleReader extends Closeable {

    @NotNull
    SubtitleRenderer getRenderer();

    /**
     * Returns the next packet of a track inside of the video, or NULL if there are no more. Subtitles from a separate file are completely in their renderer from the start, so they never have packets.
     */
    @Nullable
    Packet read() throws IOException;

    /**
     * Goes to a packet from which everything follows that is visible at the time or later.
     *
     * @param time In nanoseconds.
     */
    void seek(long time) throws IOException;

    @Override
    void close();

}
