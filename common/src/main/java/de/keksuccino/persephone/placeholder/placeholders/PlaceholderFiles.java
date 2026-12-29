package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.file.PathProtection;
import de.keksuccino.persephone.file.PathUtils;
import de.keksuccino.persephone.file.UserPathResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Decides which files placeholders and the images of Markdown texts can read. Texts often come from modpacks, so placeholders must never reach files outside of the game directory and {@code .minecraft}, or files that
 * {@link PathProtection#MINECRAFT} protects.
 *
 * <p>All mods share these rules. They can add more protected files, but never remove any. Do that while the game starts, before the first text gets parsed:</p>
 * <pre>{@code
 * PlaceholderFiles.protect("config/mymod/secrets");
 * PlaceholderFiles.allowRelocated("config/mymod");
 * }</pre>
 */
public final class PlaceholderFiles {

    private static final Object RULES_LOCK = new Object();
    private static final List<String> RELOCATED_DIRECTORIES = new ArrayList<>();
    private static PathProtection protection = PathProtection.MINECRAFT;
    private static volatile UnaryOperator<String> pathConverter = UnaryOperator.identity();
    @Nullable
    private static volatile Resolvers resolvers;

    private PlaceholderFiles() {
    }

    // ---------------------------------------- Rules ----------------------------------------

    /**
     * Stops placeholders and the images of Markdown texts from reading these files and directories, for example because there are secrets in them. Call this while the game starts. It counts for the
     * texts of all mods and can't be undone.
     *
     * <p>Code that reads files without this class can still read them.</p>
     *
     * @param paths Relative to the game directory and to {@code .minecraft}, for example {@code config/mymod/secrets}. A directory also protects everything in it. The paths don't have to exist. Every
     *              part of a path can have one {@code *} in it, which stands for any text.
     */
    public static void protect(@NotNull String... paths) {
        synchronized (RULES_LOCK) {
            protection = protection.toBuilder().protect(PathProtection.Access.NONE, paths).build();
            resolvers = null;
        }
        Placeholders.clearLoadedContent();
    }

    /**
     * Lets placeholders read the directories of your mod even if the user replaced them with a link to another place, for example on another drive. Without this, such a link counts as leaving the
     * game directory, so nothing in it can get read. Call this while the game starts.
     *
     * <p><b>Only use this for directories of your own mod</b>, because the texts of all mods can read the files behind the link then.</p>
     *
     * @param directories Relative to the game directory and to {@code .minecraft}, for example {@code config/mymod}. They don't have to exist.
     */
    public static void allowRelocated(@NotNull String... directories) {
        synchronized (RULES_LOCK) {
            RELOCATED_DIRECTORIES.addAll(List.of(directories));
            resolvers = null;
        }
        Placeholders.clearLoadedContent();
    }

    /**
     * Adds a function that changes the paths people wrote before they get resolved, for example to remove an own prefix. The result still has to follow all rules.
     *
     * @param converter Has to be thread-safe.
     */
    public static void addPathConverter(@NotNull UnaryOperator<String> converter) {
        Objects.requireNonNull(converter);
        synchronized (RULES_LOCK) {
            UnaryOperator<String> previous = pathConverter;
            pathConverter = path -> converter.apply(previous.apply(path));
        }
        Placeholders.clearLoadedContent();
    }

    // ---------------------------------------- Resolving ----------------------------------------

    /**
     * Turns a path from a text into the path of the real file, and checks if placeholders can read it. <b>Every placeholder that reads files has to use this</b>, because nothing else stops a text
     * from reading protected files or ones outside of the allowed directories.
     *
     * <p>Paths like {@code /config/file.txt} lead to the game directory, and ones like {@code .minecraft/config/file.txt} to the default Minecraft directory.</p>
     *
     * <p>This accesses the drive, so it's too slow for every frame. Give this method to a {@link PlaceholderFileCache} instead, which also reads the file in the background. Code that reads the file
     * itself has to call {@link UserPathResolver.ResolvedPath#revalidate()} right before that, because links can change at any time.</p>
     *
     * @throws SecurityException If placeholders can't read the file. The path also must not have {@code ..} in it.
     * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the path.
     */
    @NotNull
    public static UserPathResolver.ResolvedPath resolve(@NotNull String path) throws IOException {
        return resolve(getResolvers().allDirectories(), path);
    }

    /**
     * Like {@link #resolve(String)}, but only for files in the game directory. A {@code .minecraft} at the start of the path has no special meaning.
     */
    @NotNull
    public static UserPathResolver.ResolvedPath resolveInGameDirectory(@NotNull String path) throws IOException {
        return resolve(getResolvers().gameDirectory(), path);
    }

    @NotNull
    static UserPathResolver.ResolvedPath resolve(@NotNull UserPathResolver resolver, @NotNull String path) throws IOException {
        String convertedPath = PathUtils.normalizeSeparators(pathConverter.apply(path));
        if (("/" + convertedPath + "/").contains("/../")) throw new SecurityException("Paths can't have '..' in them: " + path);
        return resolver.resolve(convertedPath);
    }

    @NotNull
    private static Resolvers getResolvers() throws IOException {
        Resolvers current = resolvers;
        if (current != null) return current;
        synchronized (RULES_LOCK) {
            if (resolvers == null) resolvers = new Resolvers(createBuilder().build(), createBuilder().addMinecraftDirectory().build());
            return resolvers;
        }
    }

    @NotNull
    private static UserPathResolver.Builder createBuilder() {
        return UserPathResolver.forGameDirectory().relocatable(RELOCATED_DIRECTORIES.toArray(String[]::new)).protection(protection);
    }

    /**
     * For code that runs without a game, like tests. NULL uses the real directories again.
     */
    static void setResolvers(@Nullable Resolvers newResolvers) {
        resolvers = newResolvers;
    }

    record Resolvers(@NotNull UserPathResolver gameDirectory, @NotNull UserPathResolver allDirectories) {
    }

}
