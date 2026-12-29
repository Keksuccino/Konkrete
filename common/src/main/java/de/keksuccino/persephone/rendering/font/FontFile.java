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
 * Where a {@link SmoothFont} gets one of its files from. Supports TTF, OTF and WOFF2 files, no matter what their names are. Creating one doesn't read anything yet, and two of them are equal if they have the same source.
 *
 * <p>Fonts that use the same object, or versions of it from {@link #onlyFor}, also share the loaded file. So keep big files that multiple fonts need in a constant.</p>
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

    @NotNull
    public static FontFile of(@NotNull Path file) {
        Path absolute = file.toAbsolutePath().normalize();
        return create(absolute.toString(), () -> Files.newInputStream(absolute));
    }

    /**
     * @param name identifies the file and shows up in the log, so different files need different names
     * @param opener gets called in a background thread most of the time, and again every time the font has to load again
     */
    @NotNull
    public static FontFile of(@NotNull String name, @NotNull IoSupplier<InputStream> opener) {
        return create(Objects.requireNonNull(name), Objects.requireNonNull(opener));
    }

    /**
     * Finds all TTF, OTF and WOFF2 files in a folder of the assets and its subfolders, sorted by path. Only works after Minecraft loaded its resources, so it's best used with {@link SmoothFont#builder(IoSupplier)}.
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
     * Finds all TTF, OTF and WOFF2 files that are directly in a folder on the disk, sorted by name.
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
     * Only uses the file for characters of these scripts, and for characters that belong to no script, like symbols and punctuation. The font has to load all of its files to find out that none of them
     * has a character, so this keeps it from loading big files for text they can't draw anyway.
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
