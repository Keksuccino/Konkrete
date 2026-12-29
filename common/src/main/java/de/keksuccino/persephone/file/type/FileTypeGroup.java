package de.keksuccino.persephone.file.type;

import de.keksuccino.persephone.web.RemoteFileInfo;
import de.keksuccino.persephone.web.WebUrls;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Multiple file types together, for example everything a file chooser should show. Also finds out which of its types a file has.
 *
 * <pre>{@code
 * FileType type = FileTypeGroup.ALL.detect(file);
 * FileTypeGroup icons = FileTypeGroup.of(Component.translatable("mymod.icons"), FileTypes.PNG, FileTypes.ICO);
 * }</pre>
 *
 * <p>All methods that look for a type return NULL if none fits. If multiple types fit, the first one in the group wins.</p>
 */
public final class FileTypeGroup {

    /** All types in the {@link FileTypeRegistry}. */
    public static final FileTypeGroup ALL = of(Component.translatable("persephone.file_type.group.all"), FileTypeRegistry::getAll);
    /**
     * All image types in the {@link FileTypeRegistry}, also the ones that other mods added.
     *
     * <p><b>That doesn't mean that all of them can get loaded.</b> A file chooser with this group could offer files that don't work, so use {@link FileCodecs#getGroup()} or a group of your own for
     * that.</p>
     */
    public static final FileTypeGroup IMAGES = ofKind("images", MediaKind.IMAGE);
    /** All audio types in the {@link FileTypeRegistry}, also the ones that other mods added. Not all of them can get loaded, so don't use it for file choosers, see {@link #IMAGES}. */
    public static final FileTypeGroup AUDIO = ofKind("audio", MediaKind.AUDIO);
    /** All video types in the {@link FileTypeRegistry}, also the ones that other mods added. Not all of them can get loaded, so don't use it for file choosers, see {@link #IMAGES}. */
    public static final FileTypeGroup VIDEOS = ofKind("videos", MediaKind.VIDEO);
    /** All types of text files in the {@link FileTypeRegistry}, like Markdown, JSON and config files, also the ones that other mods added. */
    public static final FileTypeGroup TEXT = ofKind("text", MediaKind.TEXT);

    private static final String PLAIN_TEXT_MIME_TYPE = "text/plain";

    private final Component displayName;
    private final Supplier<List<FileType>> types;

    private FileTypeGroup(@NotNull Component displayName, @NotNull Supplier<List<FileType>> types) {
        this.displayName = displayName;
        this.types = types;
    }

    /**
     * A group with only one type, and with the name of that type.
     */
    @NotNull
    public static FileTypeGroup of(@NotNull FileType type) {
        return of(type.getDisplayName(), type);
    }

    @NotNull
    public static FileTypeGroup of(@NotNull Component displayName, @NotNull FileType... types) {
        List<FileType> list = List.of(types);
        return of(displayName, () -> list);
    }

    /**
     * @param types Gets called every time the group needs its types, so they can change later. Should be fast.
     */
    @NotNull
    public static FileTypeGroup of(@NotNull Component displayName, @NotNull Supplier<List<FileType>> types) {
        return new FileTypeGroup(displayName, types);
    }

    @NotNull
    private static FileTypeGroup ofKind(@NotNull String name, @NotNull MediaKind kind) {
        return of(Component.translatable("persephone.file_type.group." + name), () -> FileTypeRegistry.getAll(kind));
    }

    @NotNull
    public Component getDisplayName() {
        return this.displayName;
    }

    /**
     * @return The name with all extensions after it, like {@code Images (*.png, *.jpg)}.
     */
    @NotNull
    public Component getDisplayNameWithExtensions() {
        String extensions = String.join(", ", this.getExtensions().stream().map(extension -> "*." + extension).toList());
        return extensions.isEmpty() ? this.displayName : Component.empty().append(this.displayName).append(" (" + extensions + ")");
    }

    @NotNull
    public List<FileType> getTypes() {
        return this.types.get();
    }

    /**
     * @return The extensions of all types, in lower case and without the dot.
     */
    @NotNull
    public List<String> getExtensions() {
        return this.getTypes().stream().flatMap(type -> type.getExtensions().stream()).distinct().toList();
    }

    public boolean contains(@NotNull FileType type) {
        return this.getTypes().contains(type);
    }

    // ---------------------------------------- Only names ----------------------------------------

    /**
     * Fast enough to filter whole directories, because it only looks at the extension. See {@link #detect(Path)} for looking at the content.
     */
    @Nullable
    public FileType findByName(@NotNull Path file) {
        return this.find(type -> type.matchesName(file));
    }

    /**
     * Only looks at the extension.
     *
     * @param fileName A file name, or a path with any separators, like the path of an {@link Identifier}.
     */
    @Nullable
    public FileType findByName(@NotNull String fileName) {
        return this.find(type -> type.matchesName(fileName));
    }

    /**
     * Only looks at the URL itself, without asking the server.
     *
     * @return Also NULL if it isn't a complete {@code http://} or {@code https://} URL.
     */
    @Nullable
    public FileType findByUrl(@NotNull String url) {
        URI parsedUrl = WebUrls.parse(url);
        return (parsedUrl != null) ? this.find(type -> type.matchesUrl(parsedUrl)) : null;
    }

    /**
     * @param mimeType Can have more after the type, like {@code text/plain; charset=utf-8}.
     */
    @Nullable
    public FileType findByMimeType(@NotNull String mimeType) {
        return this.find(type -> type.matchesMimeType(mimeType));
    }

    /**
     * @param start The first {@link FileSignature#MAX_BYTES} bytes of the file, or the whole file if it is shorter than that.
     */
    @Nullable
    public FileType findByContent(byte @NotNull [] start) {
        return this.find(type -> type.matchesContent(start));
    }

    @Nullable
    private FileType find(@NotNull Predicate<FileType> filter) {
        for (FileType type : this.getTypes()) {
            if (filter.test(type)) return type;
        }
        return null;
    }

    // ---------------------------------------- Content ----------------------------------------

    /**
     * Finds out the type of a file by reading the start of it, so it also works for files with a wrong extension. The extension decides if the content fits to multiple types, like ZIP and JAR, or to
     * none, like all kinds of text.
     *
     * <p><b>This is no check that a file is valid.</b> If the content fits to no type of this group, the extension counts, even if the file has something completely different in it.
     * {@link FileType#matchesContent(byte[])} tells if the content really fits to a type.</p>
     *
     * @return NULL if neither the content nor the extension fits to a type of this group.
     * @throws IOException If the file doesn't exist or can't get read.
     */
    @Nullable
    public FileType detect(@NotNull Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return this.detect(in, this.findByName(file));
        }
    }

    /**
     * Finds out the type of a file in a resource pack, data pack or mod, the same way as {@link #detect(Path)}. If its content fits to no type of this group, only the extension counts, so this is no
     * check that the file is valid.
     *
     * @param resources On the client, that's {@code Minecraft.getInstance().getResourceManager()} for resource packs.
     * @return NULL if neither the content nor the extension fits to a type of this group.
     * @throws IOException If the file doesn't exist or can't get read.
     */
    @Nullable
    public FileType detect(@NotNull ResourceManager resources, @NotNull Identifier location) throws IOException {
        try (InputStream in = resources.open(location)) {
            return this.detect(in, this.findByName(location.getPath()));
        }
    }

    @Nullable
    private FileType detect(@NotNull InputStream in, @Nullable FileType typeByName) throws IOException {
        byte[] start = in.readNBytes(FileSignature.MAX_BYTES);
        if ((typeByName != null) && typeByName.matchesContent(start)) return typeByName;
        FileType typeByContent = this.findByContent(start);
        return (typeByContent != null) ? typeByContent : typeByName;
    }

    /**
     * Finds out the type of a file on the web. If the URL doesn't tell it, this asks the server without downloading the file. That blocks for up to 10 seconds, so don't do this in the main thread.
     *
     * <p><b>Never use this for URLs that come from other players, servers or downloaded content</b>, because they could lead to the router or other devices of the user. For those, use
     * {@link RemoteFileInfo#fetch(de.keksuccino.persephone.web.WebRequest)} with {@link de.keksuccino.persephone.web.WebRequest#blockLocalAddresses()}, and give the result to
     * {@link #findByMimeType(String)} and {@link #findByName(String)}.</p>
     *
     * @return NULL if neither the URL nor the answer of the server fits to a type of this group.
     * @throws IOException If the server has to get asked, but doesn't answer or answers with an error.
     */
    @Nullable
    public FileType detectWeb(@NotNull String url) throws IOException {
        FileType typeByUrl = this.findByUrl(url);
        if (typeByUrl != null) return typeByUrl;
        RemoteFileInfo info = RemoteFileInfo.fetch(url);
        String mimeType = info.contentType().mimeType();
        FileType typeByName = this.findByName(info.fileName());
        // Many servers say that every kind of text is plain text, so the name knows it better
        if ((typeByName != null) && (typeByName.matchesMimeType(mimeType) || mimeType.equals(PLAIN_TEXT_MIME_TYPE))) return typeByName;
        FileType typeByMimeType = this.findByMimeType(mimeType);
        return (typeByMimeType != null) ? typeByMimeType : typeByName;
    }

}
