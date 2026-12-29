package de.keksuccino.persephone.file.type;

import de.keksuccino.persephone.web.WebLimits;
import de.keksuccino.persephone.web.WebUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Turns the content of a file into an object. {@link FileCodecs} finds the right codec for a file.
 *
 * <pre>{@code
 * FileCodec<String> codec = FileUtils::readText;
 * }</pre>
 *
 * <p>Most codecs only have to read a stream. The other methods open one by default and close it after that. Override them if there is a better way, for example because the object keeps reading the file
 * in the background.</p>
 *
 * @param <T> What the file gets turned into.
 */
@FunctionalInterface
public interface FileCodec<T> {

    /**
     * Reads everything that is left in the stream. The caller has to close it.
     *
     * @throws IOException If the content can't get read or isn't valid.
     */
    @NotNull
    T read(@NotNull InputStream in) throws IOException;

    @NotNull
    default T read(@NotNull Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return this.read(in);
        }
    }

    /**
     * Reads a file from a resource pack, data pack or mod.
     */
    @NotNull
    default T read(@NotNull ResourceManager resources, @NotNull Identifier location) throws IOException {
        try (InputStream in = resources.open(location)) {
            return this.read(in);
        }
    }

    /**
     * Downloads a file and reads it. Blocks until that is done, so don't call it in the main thread, except if the codec says that it loads in the background.
     *
     * <p><b>Never use this for URLs that come from other players, servers or downloaded content</b>, because they could lead to the router or other devices of the user. Send a
     * {@link de.keksuccino.persephone.web.WebRequest} with {@link de.keksuccino.persephone.web.WebRequest#blockLocalAddresses()} for those, and give its stream to {@link #read(InputStream)}.</p>
     *
     * <p>By default, the file can have up to 256 MB, and downloading it can take up to 5 minutes, see {@link WebLimits#GENERAL}.</p>
     *
     * @throws IOException If the server can't be reached, answers with an error or goes over the limits, or if the content isn't valid.
     */
    @NotNull
    default T readWeb(@NotNull String url) throws IOException {
        try (InputStream in = WebUtils.openStream(url, WebLimits.GENERAL)) {
            return this.read(in);
        }
    }

}
