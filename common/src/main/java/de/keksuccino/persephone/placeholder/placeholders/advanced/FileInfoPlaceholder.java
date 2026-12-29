package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFileCache;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFiles;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;

/**
 * Returns something about a local file, like its size.
 */
public final class FileInfoPlaceholder extends BuiltInPlaceholder {

    private static final Parameter PATH = Parameter.builder("path", ParameterType.FILE).localizationKey("persephone.placeholders.params.path").defaultValue("/options.txt").build();

    private final String fallback;
    private final PlaceholderFileCache<String> files;

    /**
     * @param fallback The text for files that don't exist or didn't get read yet.
     */
    public FileInfoPlaceholder(@NotNull String id, @NotNull String fallback, @NotNull PlaceholderFileCache.Reader<String> reader) {
        this(id, fallback, reader, PlaceholderFiles::resolve);
    }

    FileInfoPlaceholder(@NotNull String id, @NotNull String fallback, @NotNull PlaceholderFileCache.Reader<String> reader, @NotNull PlaceholderFileCache.PathResolver pathResolver) {
        super(id, Category.FILES, PlaceholderAvailability.EVERYWHERE, PATH);
        this.fallback = fallback;
        this.files = new PlaceholderFileCache<>("Persephone-FileInfoPlaceholder", pathResolver, reader, fallback);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String path = dps.getValue(PATH);
        String info = ((path != null) && !path.isBlank()) ? this.files.getFresh(path.trim()) : null;
        return (info != null) ? info : this.fallback;
    }

    /**
     * Forgets all files, so they get read again.
     */
    public void clearLoadedContent() {
        this.files.clear();
    }

}
