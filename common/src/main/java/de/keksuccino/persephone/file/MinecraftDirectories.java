package de.keksuccino.persephone.file;

import de.keksuccino.persephone.platform.Services;
import org.apache.commons.lang3.SystemUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.file.Path;

/**
 * Knows where Minecraft keeps its files.
 */
public final class MinecraftDirectories {

    private MinecraftDirectories() {
    }

    /**
     * @return The absolute path of the directory the game or server runs in, which has the {@code mods} and {@code config} directories. Also works before Minecraft is set up.
     */
    @NotNull
    public static Path getGameDirectory() {
        return Services.PLATFORM.getGameDirectory().toAbsolutePath().normalize();
    }

    /**
     * @return The absolute path of the {@code .minecraft} directory of the vanilla launcher. That is not the game directory if another launcher or a custom game directory
     *         gets used, and it may not even exist.
     */
    @NotNull
    public static Path getDefaultMinecraftDirectory() {
        Path userHome = Path.of(System.getProperty("user.home", ""));
        return resolveDefaultMinecraftDirectory(SystemUtils.IS_OS_WINDOWS, SystemUtils.IS_OS_MAC, userHome, System.getenv("APPDATA")).toAbsolutePath().normalize();
    }

    @NotNull
    static Path resolveDefaultMinecraftDirectory(boolean windows, boolean macOS, @NotNull Path userHome, @Nullable String appData) {
        if (windows) return (((appData != null) && !appData.isBlank()) ? Path.of(appData) : userHome.resolve("AppData").resolve("Roaming")).resolve(".minecraft");
        if (macOS) return userHome.resolve("Library").resolve("Application Support").resolve("minecraft");
        return userHome.resolve(".minecraft");
    }

}
