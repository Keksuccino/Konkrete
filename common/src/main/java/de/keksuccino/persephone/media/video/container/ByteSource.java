package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.io.IOException;

/**
 * Random access to the bytes of a video or subtitle file. Everything that opens such files accepts one, for example {@link de.keksuccino.persephone.media.video.Demuxers#open(ByteSource)},
 * {@link de.keksuccino.persephone.media.video.VideoReader#open(ByteSource)} and {@link de.keksuccino.persephone.media.video.player.VideoPlayer#ofSource(ByteSource, String)}.<br>
 * {@link FileByteSource} is for local files, and {@link ArrayByteSource} for files in memory. To play a video from an {@link java.io.InputStream}, nobody needs a source, {@code VideoPlayer.ofStream}
 * can do that. Only everything else needs a new implementation.<br><br>
 *
 * Whatever a source gets passed to also closes it. That's why every {@link Demuxer} needs a source of its own, even if several of them read the same file.<br><br>
 *
 * Rules for new implementations:
 * <ul>
 *     <li>The file doesn't have to be complete yet. {@link #read(long, byte[], int, int)} waits then until the bytes are there. <b>A source whose reads can wait also has to override
 *     {@link #available(long)}.</b></li>
 *     <li>Only one thread at a time uses a source, but every thread can close it, at any time. {@link #close()} has to end a waiting read with an {@link IOException}, otherwise that thread would wait
 *     forever.</li>
 *     <li>A source can also end a waiting read with an {@link IOException} without getting closed, for example because the user cancelled something. A demuxer stays at its position then, and can try
 *     the same again later.</li>
 * </ul>
 */
public interface ByteSource extends Closeable {

    /**
     * Reads bytes at any position. Can return fewer bytes than asked for, like {@link java.io.InputStream#read(byte[], int, int)}. If there are none at this position yet, it waits until at least one
     * is there.<br>
     * Never return 0 or -1 only because a download is slow. Demuxers take both as the end of the video, so the rest of it would be missing.
     *
     * @return How many bytes got read, at least 1 if the length isn't 0, or -1 if the position is at or behind the end.
     */
    int read(long position, byte @NotNull [] target, int offset, int length) throws IOException;

    /**
     * Size of the complete video in bytes, or -1 as long as it isn't known. Never waits.
     */
    long size() throws IOException;

    /**
     * How many bytes in a row can get read from this position on without waiting for a download, or 0 if a read would have to wait. Can be larger than the rest of the video. Never waits.<br>
     * <b>Every source whose reads can wait has to override this.</b> By default, everything counts as already there. Opening a video and seeking would then jump to parts that aren't downloaded yet,
     * often to the end of the file, and wait until the download gets there.
     */
    default long available(long position) throws IOException {
        return Long.MAX_VALUE;
    }

}
