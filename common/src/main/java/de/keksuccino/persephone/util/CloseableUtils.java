package de.keksuccino.persephone.util;

import org.apache.commons.io.IOUtils;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;

/**
 * Closes streams, connections and other resources.
 */
public class CloseableUtils {

    /**
     * Closes the resource and ignores all exceptions that happen while doing that. Only use this if a failure doesn't matter, for example after reading a file or for cleaning up after another error. When
     * writing a file, a failure while closing can mean that some of the data is missing.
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

}
