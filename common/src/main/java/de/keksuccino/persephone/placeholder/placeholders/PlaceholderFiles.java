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
     * Stops placeholders from reading these files and directories.
     *
     * @param paths See {@link PathProtection.Builder#protect(PathProtection.Access, String...)}.
     */
    public static void protect(@NotNull String... paths) {
        synchronized (RULES_LOCK) {
            protection = protection.toBuilder().protect(PathProtection.Access.NONE, paths).build();
            resolvers = null;
        }
        Placeholders.clearLoadedContent();
    }

    /**
     * @param directories Directories of your own mod that users may replace with a link to another place, see {@link UserPathResolver.Builder#relocatable(String...)}.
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
     * Resolves paths like {@code /config/file.txt} in the game directory, and ones like {@code .minecraft/config/file.txt} in the default Minecraft directory.
     *
     * @throws SecurityException If placeholders can't read the file. The path also must not have {@code ..} in it.
     * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the path.
     */
    @NotNull
    public static UserPathResolver.ResolvedPath resolve(@NotNull String path) throws IOException {
        return resolve(getResolvers().allDirectories(), path);
    }

    /**
     * Like {@link #resolve(String)}, but {@code .minecraft} has no special meaning.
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
