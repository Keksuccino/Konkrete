package de.keksuccino.persephone.file;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.nio.file.Path;

/**
 * Where Persephone keeps its own files in the game directory. Other mods should use their own directories. The directories don't have to exist yet.
 */
@ApiStatus.Internal
public final class PersephoneDirectories {

    private PersephoneDirectories() {
    }

    /**
     * For what has to be remembered until the next start of the game.
     */
    @NotNull
    public static Path getDataDirectory() {
        return MinecraftDirectories.getGameDirectory().resolve("persephone_data");
    }

    /**
     * For files that only exist while something uses them, see {@link TempPath}.
     */
    @NotNull
    public static Path getTempDirectory() {
        return MinecraftDirectories.getGameDirectory().resolve(".persephone_temp");
    }

}
