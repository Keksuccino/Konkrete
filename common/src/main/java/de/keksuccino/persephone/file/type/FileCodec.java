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
     * Blocks by default, so don't call it in the main thread, except if the codec says that it loads in the background. Uses {@link WebLimits#GENERAL} by default.
     */
    @NotNull
    default T readWeb(@NotNull String url) throws IOException {
        try (InputStream in = WebUtils.openStream(url, WebLimits.GENERAL)) {
            return this.read(in);
        }
    }

}
