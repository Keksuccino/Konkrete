package de.keksuccino.persephone.hud.weave;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Collection;

/**
 * What the code that changes classes has to know about the installed mods. It runs before the normal services of Persephone exist, so every mod loader has its own small implementation.
 */
@ApiStatus.Internal
public interface ModSources {

    /** For classes that don't belong to a mod, or if nobody knows to which one. */
    String UNKNOWN_MOD = "unknown";
    String MINECRAFT = "minecraft";

    /**
     * Finds out which mod has a class, without loading the class.
     *
     * @param internalName the name with slashes, like {@code com/example/MyMod}
     * @return {@link #UNKNOWN_MOD} if it isn't from a mod.
     */
    @NotNull
    String getModOfClass(@NotNull String internalName);

    /**
     * Opens the file of a class as it is in the JAR, so without any changes.
     *
     * @param internalName the name with slashes
     * @return NULL if it isn't from a mod.
     */
    @Nullable
    InputStream openClass(@NotNull String internalName) throws IOException;

    @NotNull
    Collection<String> getModIds();

    /**
     * @return True if the first mod depends on the second one or contains it, also if something else is in between. Always false if it's the same mod.
     */
    boolean needs(@NotNull String modId, @NotNull String otherModId);

    /**
     * Returns all JARs and folders with classes of mods, also the ones inside of other mods, but without the game and the mod loader.
     */
    @NotNull
    Collection<Path> getClassRoots();

    /**
     * Opens a file of a mod.
     *
     * @param path relative to the root of the mod, with {@code /} as separator
     * @return NULL if the mod doesn't have the file.
     */
    @Nullable
    InputStream openFile(@NotNull String modId, @NotNull String path) throws IOException;

    @NotNull
    Path getConfigDirectory();

    @NotNull
    Path getGameDirectory();

    /**
     * From now on, {@link HudWeaving#transform} has to get called for every class of a mod that gets loaded. Gets called once, as soon as everything for that is ready. Not before, because on some mod loaders,
     * the classes that are needed for that would have to go through it too.
     */
    void startTransforming();

}
