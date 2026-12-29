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
     * For files that have to survive a restart of the game, like the last world or server that the player joined. Nothing ever deletes them automatically. {@link FileUtils} creates the directory when
     * it writes the first file. What is only needed for a while belongs in {@link #getTempDirectory()}.
     */
    @NotNull
    public static Path getDataDirectory() {
        return MinecraftDirectories.getGameDirectory().resolve("persephone_data");
    }

    /**
     * For files that only exist while something uses them, like a web video while it plays. All parts of Persephone that need temporary files should put them in here, and not in the temp directory of the
     * system. What has to survive a restart belongs in {@link #getDataDirectory()}.
     *
     * <p><b>Always create the files with {@link TempPath}</b>, so they get deleted when they get closed, or at the latest when the game exits. Everything else would stay in here forever, because nothing
     * empties this directory when the game starts.</p>
     *
     * <p>That's also why {@link TempPath#openChannel(Path, String)} is the best choice. Its files are gone after a crash too, at least on most systems. The other methods of {@link TempPath} are only for
     * code that needs a real path, and their files stay in here after a crash. A feature that needs them has to take care of that.</p>
     */
    @NotNull
    public static Path getTempDirectory() {
        return MinecraftDirectories.getGameDirectory().resolve(".persephone_temp");
    }

}
