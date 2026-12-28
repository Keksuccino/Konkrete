package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFileCache;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFiles;
import org.jetbrains.annotations.NotNull;

/**
 * Returns something about a local file, like its size.
 */
public final class FileInfoPlaceholder extends BuiltInPlaceholder {

    private static final String PATH = "path";

    private final String fallback;
    private final PlaceholderFileCache<String> files;

    /**
     * @param fallback The text for files that don't exist or didn't get read yet.
     */
    public FileInfoPlaceholder(@NotNull String id, @NotNull String fallback, @NotNull PlaceholderFileCache.Reader<String> reader) {
        this(id, fallback, reader, PlaceholderFiles::resolve);
    }

    FileInfoPlaceholder(@NotNull String id, @NotNull String fallback, @NotNull PlaceholderFileCache.Reader<String> reader, @NotNull PlaceholderFileCache.PathResolver pathResolver) {
        super(id, PlaceholderCategory.ADVANCED, PATH, "/options.txt");
        this.fallback = fallback;
        this.files = new PlaceholderFileCache<>("Persephone-FileInfoPlaceholder", pathResolver, reader, fallback);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String path = dps.getString(PATH, "").trim();
        String info = path.isEmpty() ? null : this.files.getFresh(path);
        return (info != null) ? info : this.fallback;
    }

    /**
     * Forgets all files, so they get read again.
     */
    public void clearLoadedContent() {
        this.files.clear();
    }

}
