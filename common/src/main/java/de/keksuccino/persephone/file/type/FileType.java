package de.keksuccino.persephone.file.type;

import de.keksuccino.persephone.file.PathUtils;
import de.keksuccino.persephone.web.ContentType;
import de.keksuccino.persephone.web.WebUrls;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * A file format, like PNG or Markdown. {@link FileTypes} has the common ones, and mods can add their own:
 *
 * <pre>{@code
 * public static final FileType MODEL = FileTypeRegistry.register(FileType.builder(Identifier.fromNamespaceAndPath("mymod", "model"), MediaKind.OTHER)
 *         .extensions("mymodel")
 *         .mimeTypes("application/x-mymodel")
 *         .signature(FileSignature.text(0, "MYMODEL"))
 *         .build());
 * }</pre>
 *
 * <p>A type only describes the format, so all mods can share it. See {@link FileCodecs} for loading files of a type, and {@link FileTypeGroup} for finding out the type of a file.</p>
 */
public final class FileType {

    private final Identifier id;
    private final MediaKind kind;
    private final List<String> extensions;
    /** The extensions with a dot, so checking names doesn't have to create any strings. */
    private final String[] suffixes;
    private final List<String> mimeTypes;
    @Nullable
    private final FileSignature signature;
    @Nullable
    private final Predicate<URI> urlFilter;
    private final boolean animated;
    private final Component displayName;

    private FileType(@NotNull Builder builder) {
        this.id = builder.id;
        this.kind = builder.kind;
        this.extensions = List.copyOf(builder.extensions);
        this.suffixes = this.extensions.stream().map(extension -> "." + extension).toArray(String[]::new);
        this.mimeTypes = List.copyOf(builder.mimeTypes);
        this.signature = builder.signature;
        this.urlFilter = builder.urlFilter;
        this.animated = builder.animated;
        String defaultName = this.extensions.isEmpty() ? this.id.getPath() : this.extensions.getFirst();
        this.displayName = (builder.displayName != null) ? builder.displayName : Component.literal(defaultName.toUpperCase(Locale.ROOT));
    }

    /**
     * @param id Has to be unique, so use the mod ID as namespace.
     */
    @NotNull
    public static Builder builder(@NotNull Identifier id, @NotNull MediaKind kind) {
        return new Builder(id, kind);
    }

    @NotNull
    public Identifier getId() {
        return this.id;
    }

    @NotNull
    public MediaKind getKind() {
        return this.kind;
    }

    /**
     * @return All extensions in lower case and without the dot. The first one is the most common one.
     */
    @NotNull
    public List<String> getExtensions() {
        return this.extensions;
    }

    /**
     * @return All MIME types in lower case, like {@code image/png}. The first one is the official one.
     */
    @NotNull
    public List<String> getMimeTypes() {
        return this.mimeTypes;
    }

    /**
     * @return If files of this type can have an animation in them. Doesn't include videos.
     */
    public boolean isAnimated() {
        return this.animated;
    }

    /**
     * @return The name for players. That's the extension in upper case for most types.
     */
    @NotNull
    public Component getDisplayName() {
        return this.displayName;
    }

    // ---------------------------------------- Checks ----------------------------------------

    /**
     * Only looks at the extension, not at the content of the file. Upper and lower case don't matter. {@link FileTypeGroup#detect(Path)} also looks at the content.
     */
    public boolean matchesName(@NotNull Path file) {
        return PathUtils.hasExtension(file, this.suffixes);
    }

    /**
     * Only looks at the extension. Upper and lower case don't matter.
     *
     * @param fileName A file name, or a path with any separators, like the path of an {@link Identifier}.
     */
    public boolean matchesName(@NotNull String fileName) {
        return PathUtils.hasExtension(fileName, this.suffixes);
    }

    /**
     * Only looks at the URL itself, without asking the server. Many URLs don't tell the type, see {@link FileTypeGroup#detectWeb(String)} for that.
     */
    public boolean matchesUrl(@NotNull URI url) {
        String fileName = WebUrls.getFileName(url);
        if ((fileName != null) && this.matchesName(fileName)) return true;
        // Something like "/download?file=image.png"
        String query = url.getRawQuery();
        if ((query != null) && this.matchesName(WebUrls.decode(query))) return true;
        return (this.urlFilter != null) && this.urlFilter.test(url);
    }

    /**
     * @param mimeType Can have more after the type, like {@code text/plain; charset=utf-8}.
     */
    public boolean matchesMimeType(@NotNull String mimeType) {
        return this.mimeTypes.contains(ContentType.parse(mimeType).mimeType());
    }

    /**
     * @return If files of this type can get recognized by their content. That isn't possible for text, for example.
     */
    public boolean hasSignature() {
        return this.signature != null;
    }

    /**
     * @param start The first {@link FileSignature#MAX_BYTES} bytes of the file, or the whole file if it is shorter than that.
     * @return FALSE if the content is something else, or if this type has no signature.
     */
    public boolean matchesContent(byte @NotNull [] start) {
        return (this.signature != null) && this.signature.matches(start);
    }

    @Override
    public String toString() {
        return this.id.toString();
    }

    public static final class Builder {

        private final Identifier id;
        private final MediaKind kind;
        private final List<String> extensions = new ArrayList<>();
        private final List<String> mimeTypes = new ArrayList<>();
        @Nullable
        private FileSignature signature;
        @Nullable
        private Predicate<URI> urlFilter;
        private boolean animated = false;
        @Nullable
        private Component displayName;

        private Builder(@NotNull Identifier id, @NotNull MediaKind kind) {
            this.id = id;
            this.kind = kind;
        }

        /**
         * @param extensions With or without the dot, the most common one first. Can have multiple parts, like {@code tar.gz}.
         */
        @NotNull
        public Builder extensions(@NotNull String... extensions) {
            for (String extension : extensions) {
                String name = (extension.startsWith(".") ? extension.substring(1) : extension).toLowerCase(Locale.ROOT);
                if (name.isBlank()) throw new IllegalArgumentException("Extensions can't be empty: " + this.id);
                if (!this.extensions.contains(name)) this.extensions.add(name);
            }
            return this;
        }

        /**
         * @param mimeTypes The types that servers can send for these files, like {@code image/png}, the official one first.
         */
        @NotNull
        public Builder mimeTypes(@NotNull String... mimeTypes) {
            for (String mimeType : mimeTypes) {
                String type = mimeType.toLowerCase(Locale.ROOT);
                if (type.indexOf('/') <= 0) throw new IllegalArgumentException("Not a MIME type: " + mimeType);
                if (!this.mimeTypes.contains(type)) this.mimeTypes.add(type);
            }
            return this;
        }

        /**
         * Lets files get recognized by their content, also if they have the wrong extension or none at all.
         */
        @NotNull
        public Builder signature(@Nullable FileSignature signature) {
            this.signature = signature;
            return this;
        }

        /**
         * For links that lead to this type without telling it, for example the ones of a video platform. Gets called in addition to the checks for the extension.
         */
        @NotNull
        public Builder urls(@Nullable Predicate<URI> urlFilter) {
            this.urlFilter = urlFilter;
            return this;
        }

        /**
         * @see FileType#isAnimated()
         */
        @NotNull
        public Builder animated() {
            this.animated = true;
            return this;
        }

        /**
         * Replaces the default name, which is the first extension in upper case.
         */
        @NotNull
        public Builder displayName(@Nullable Component displayName) {
            this.displayName = displayName;
            return this;
        }

        @NotNull
        public FileType build() {
            return new FileType(this);
        }

    }

}
