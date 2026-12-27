package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MinecraftDirectoriesTest {

    @Test
    void findsTheDirectoryOfTheVanillaLauncherOnEverySystem() {
        Path home = Path.of("home");
        assertEquals(Path.of("roaming/.minecraft"), MinecraftDirectories.resolveDefaultMinecraftDirectory(true, false, home, "roaming"));
        assertEquals(home.resolve("AppData/Roaming/.minecraft"), MinecraftDirectories.resolveDefaultMinecraftDirectory(true, false, home, null));
        assertEquals(home.resolve("Library/Application Support/minecraft"), MinecraftDirectories.resolveDefaultMinecraftDirectory(false, true, home, null));
        assertEquals(home.resolve(".minecraft"), MinecraftDirectories.resolveDefaultMinecraftDirectory(false, false, home, "ignored"));
    }

}
