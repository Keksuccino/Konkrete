package de.keksuccino.persephone.util;

import org.apache.commons.io.IOUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;

/**
 * Closes streams, connections and other resources.
 */
public class CloseableUtils {

    /**
     * Closes the resource and ignores all exceptions that happen while doing that. Only use this if a failure doesn't matter, for example after reading a file. When writing a file, a failure while
     * closing can mean that some of the data is missing. For cleaning up after another problem, use {@link #closeAfterProblem(AutoCloseable, Throwable)}.
     *
     * @param closeable Does nothing if this is NULL.
     */
    public static void closeQuietly(@Nullable AutoCloseable closeable) {
        if (closeable == null) return;
        if (closeable instanceof Closeable c) {
            IOUtils.closeQuietly(c);
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignore) {}
    }

    /**
     * For {@code catch} blocks that close something and throw the problem again. If closing fails too, that would normally replace the first problem, and nobody would ever find out what really went
     * wrong. So this never throws anything, and attaches the second problem to the first one instead, see {@link Throwable#getSuppressed()}. Loggers print both.
     *
     * <pre>{@code
     * FileChannel channel = FileChannel.open(file);
     * try {
     *     return new Reader(channel);
     * } catch (Throwable ex) {
     *     CloseableUtils.closeAfterProblem(channel, ex);
     *     throw ex;
     * }
     * }</pre>
     *
     * @param closeable Does nothing if this is NULL.
     * @param problem The reason why it has to get closed.
     */
    public static void closeAfterProblem(@Nullable AutoCloseable closeable, @NotNull Throwable problem) {
        if (closeable == null) return;
        try {
            closeable.close();
        } catch (Throwable ex) {
            // Can be the same one, if closing it is what went wrong first. Java doesn't allow to attach a problem to itself.
            if (ex != problem) problem.addSuppressed(ex);
        }
    }

}
