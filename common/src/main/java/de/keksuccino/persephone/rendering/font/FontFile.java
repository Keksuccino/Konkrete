package de.keksuccino.persephone.rendering.font;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.lang.Character.UnicodeScript;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.Stream;

/**
 * Where a {@link SmoothFont} gets one of its files from: the assets, the drive or anywhere else. Supports TTF, OTF and WOFF2 files, no matter what their names are.
 *
 * <p>Creating one doesn't read or check anything yet. If the file is missing or broken when a font needs it, that gets logged, and the font uses its other files. But without its main file, all of its
 * text gets drawn with Minecraft's font.</p>
 *
 * <p>Fonts that use the same object, or versions of it from {@link #onlyFor}, also share the loaded file. So keep big files that multiple fonts need in a constant. Two objects with the same source
 * are equal, but don't share anything.</p>
 */
public final class FontFile {

    private final String id;
    private final FaceLoader loader;
    /** NULL if the file gets used for all characters it has. */
    @Nullable
    private final IntPredicate characters;

    private FontFile(@NotNull String id, @NotNull FaceLoader loader, @Nullable IntPredicate characters) {
        this.id = id;
        this.loader = loader;
        this.characters = characters;
    }

    @NotNull
    private static FontFile create(@NotNull String id, @NotNull IoSupplier<InputStream> opener) {
        return new FontFile(id, new FaceLoader(id, opener), null);
    }

    /**
     * A font in the assets of a mod or resource pack, with its full path, like {@code mymod:font/my_font.ttf}. Resource packs can replace it.
     */
    @NotNull
    public static FontFile of(@NotNull Identifier location) {
        Objects.requireNonNull(location);
        return create(location.toString(), () -> Minecraft.getInstance().getResourceManager().open(location));
    }

    /**
     * A font on the drive. If the file changes, that only shows up when the font loads again, for example after a resource reload or {@link SmoothFont#unload()}.
     */
    @NotNull
    public static FontFile of(@NotNull Path file) {
        Path absolute = file.toAbsolutePath().normalize();
        return create(absolute.toString(), () -> Files.newInputStream(absolute));
    }

    /**
     * A font from anywhere else, for example from a ZIP file or the memory.
     *
     * @param name Identifies the file and shows up in the log. Different files need different names, because fonts ignore the second file with the same name.
     * @param opener Has to return a new stream every time, because it gets called again whenever the file has to load again. The stream gets closed afterwards. Mostly gets called in a background
     * thread, but it can also be the main thread. An exception means that the file can't get loaded.
     */
    @NotNull
    public static FontFile of(@NotNull String name, @NotNull IoSupplier<InputStream> opener) {
        return create(Objects.requireNonNull(name), Objects.requireNonNull(opener));
    }

    /**
     * Finds all TTF, OTF and WOFF2 files in a folder of the assets and its subfolders, sorted by path. Only works after Minecraft loaded its resources, so it's best used with
     * {@link SmoothFont#builder(IoSupplier)}.
     *
     * @return empty if the folder doesn't exist
     */
    @NotNull
    public static List<FontFile> findAll(@NotNull Identifier folder) {
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        // Vanilla also finds folders that only start with the same name
        String prefix = folder.getPath().endsWith("/") ? folder.getPath() : (folder.getPath() + "/");
        return resources.listResources(prefix.substring(0, prefix.length() - 1), location -> location.getNamespace().equals(folder.getNamespace()) && location.getPath().startsWith(prefix) && isFontFile(location.getPath()))
                .keySet().stream().sorted(Comparator.comparing(Identifier::toString)).map(FontFile::of).toList();
    }

    /**
     * Finds all TTF, OTF and WOFF2 files that are directly in a folder on the drive, sorted by name. {@link SmoothFont#builder(IoSupplier)} can call this every time the font loads, and also handles
     * the exception.
     *
     * @throws IOException if the folder doesn't exist or can't get read
     */
    @NotNull
    public static List<FontFile> findAll(@NotNull Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> isFontFile(file.toString()) && Files.isRegularFile(file)).sorted().map(FontFile::of).toList();
        }
    }

    private static boolean isFontFile(@NotNull String path) {
        String lowerCase = path.toLowerCase(Locale.ROOT);
        return lowerCase.endsWith(".ttf") || lowerCase.endsWith(".otf") || lowerCase.endsWith(".woff2");
    }

    /**
     * Returns a version of this file that a font only uses for characters of these scripts. Made for big fallbacks, like Chinese ones with several MB. To find out that none of its files has a
     * character, a font has to load all of them, so a single unknown character would load the big files for nothing.
     *
     * <pre>{@code
     * FontFile.of(location).onlyFor(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA);
     * }</pre>
     *
     * <p>This object stays the same. Both versions are equal, so if a font gets both as fallbacks, only the first one counts.</p>
     *
     * @param scripts All scripts that should come from the file. The font never uses it for others, so this Japanese example doesn't draw Latin letters. Characters that belong to no script, like
     * symbols and punctuation, always work.
     */
    @NotNull
    public FontFile onlyFor(@NotNull UnicodeScript... scripts) {
        Set<UnicodeScript> supported = EnumSet.of(UnicodeScript.COMMON, UnicodeScript.INHERITED);
        supported.addAll(List.of(scripts));
        // Java doesn't know characters that are newer than itself, and nearly all of them are emojis
        return this.onlyForCharacters(codepoint -> supported.contains(UnicodeScript.of(codepoint)) || !Character.isDefined(codepoint));
    }

    /**
     * Only uses the file for the given characters. Other ones never load it.
     */
    @NotNull
    FontFile onlyForCharacters(@NotNull IntPredicate characters) {
        return new FontFile(this.id, this.loader, characters);
    }

    boolean isUsedFor(int codepoint) {
        return (this.characters == null) || this.characters.test(codepoint);
    }

    /**
     * The same one for this file and everything {@link #onlyFor} created from it.
     */
    @NotNull
    FaceLoader loader() {
        return this.loader;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return (this == other) || ((other instanceof FontFile file) && this.id.equals(file.id));
    }

    @Override
    public int hashCode() {
        return this.id.hashCode();
    }

    @Override
    @NotNull
    public String toString() {
        return this.id;
    }

}
