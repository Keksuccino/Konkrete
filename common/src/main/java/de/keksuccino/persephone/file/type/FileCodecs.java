package de.keksuccino.persephone.file.type;

import de.keksuccino.persephone.web.WebUrls;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * All codecs of a mod that create the same kind of object, for example all image formats it can turn into textures. Loads files without having to know their type first.
 *
 * <pre>{@code
 * public static final FileCodecs<Model> MODELS = new FileCodecs<Model>(Component.translatable("mymod.models"))
 *         .register(FileTypes.JSON, JsonModel::read)
 *         .register(MyFileTypes.MODEL, BinaryModel::read);
 *
 * Model model = MODELS.read(file);
 * NativeFileDialog.openFile().filter(MODELS.getGroup()).show(result -> {
 *     if (result.file() != null) this.load(result.file());
 * });
 * }</pre>
 *
 * <p>Can get used from every thread.</p>
 *
 * @param <T> What the files get turned into.
 */
public final class FileCodecs<T> {

    private final FileTypeGroup group;
    /** Get replaced instead of changed, so reading them needs no lock. */
    private volatile Map<FileType, FileCodec<? extends T>> codecs = Map.of();
    private volatile List<FileType> types = List.of();
    @Nullable
    private volatile FileType fallback;

    /**
     * @param displayName The name of {@link #getGroup()}, for example for file choosers.
     */
    public FileCodecs(@NotNull Component displayName) {
        this.group = FileTypeGroup.of(displayName, () -> this.types);
    }

    /**
     * Replaces the codec if the type has one already.
     */
    @NotNull
    public synchronized FileCodecs<T> register(@NotNull FileType type, @NotNull FileCodec<? extends T> codec) {
        Map<FileType, FileCodec<? extends T>> newCodecs = new LinkedHashMap<>(this.codecs);
        newCodecs.put(type, codec);
        this.codecs = newCodecs;
        this.types = List.copyOf(newCodecs.keySet());
        return this;
    }

    /**
     * @param fallback Gets used for files that seem to have none of the types. By default, they can't get read. Needs a codec.
     */
    @NotNull
    public FileCodecs<T> fallback(@Nullable FileType fallback) {
        this.fallback = fallback;
        return this;
    }

    @Nullable
    public FileCodec<? extends T> get(@NotNull FileType type) {
        return this.codecs.get(type);
    }

    /**
     * @return All types that have a codec. Always up to date, also if more codecs get registered later.
     */
    @NotNull
    public FileTypeGroup getGroup() {
        return this.group;
    }

    /**
     * Reads a file with the codec that fits to its content, see {@link FileTypeGroup#detect(Path)}.
     *
     * @throws IOException If the file can't get read, or if there is no codec for it.
     */
    @NotNull
    public T read(@NotNull Path file) throws IOException {
        return this.require(this.group.detect(file), file.toString()).read(file);
    }

    /**
     * Reads a file from a resource pack, data pack or mod.
     *
     * @see #read(Path)
     * @see FileTypeGroup#detect(ResourceManager, Identifier)
     */
    @NotNull
    public T read(@NotNull ResourceManager resources, @NotNull Identifier location) throws IOException {
        return this.require(this.group.detect(resources, location), location.toString()).read(resources, location);
    }

    /**
     * Downloads a file and reads it with the codec that fits to its type. Blocks until that is done, so don't call it in the main thread. If the URL doesn't tell the type, this first asks the server,
     * see {@link FileTypeGroup#detectWeb(String)}.
     *
     * <p><b>Never use this for URLs that come from other players, servers or downloaded content</b>, because they could lead to the router or other devices of the user. For those, find the type like
     * {@link FileTypeGroup#detectWeb(String)} describes it, and get its codec with {@link #get(FileType)}. Then send a {@link de.keksuccino.persephone.web.WebRequest} with
     * {@link de.keksuccino.persephone.web.WebRequest#blockLocalAddresses()}, and give its stream to {@link FileCodec#read(java.io.InputStream)}.</p>
     *
     * @throws IOException If the server doesn't answer or answers with an error, if there is no codec for the file, or if the content isn't valid.
     */
    @NotNull
    public T readWeb(@NotNull String url) throws IOException {
        return this.require(this.group.detectWeb(url), WebUrls.hideSecrets(url)).readWeb(url);
    }

    @NotNull
    private FileCodec<? extends T> require(@Nullable FileType type, @NotNull String source) throws IOException {
        FileType usedType = (type != null) ? type : this.fallback;
        FileCodec<? extends T> codec = (usedType != null) ? this.codecs.get(usedType) : null;
        if (codec == null) throw new IOException("Files of this type are not supported: " + source);
        return codec;
    }

}
