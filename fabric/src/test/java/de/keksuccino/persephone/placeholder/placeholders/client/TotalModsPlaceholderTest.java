package de.keksuccino.persephone.placeholder.placeholders.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TotalModsPlaceholderTest {

    @Test
    void countsTheFilesOfAllMods(@TempDir Path directory) throws IOException {
        for (String name : new String[]{"a.jar", "b.JAR", "c.jar.disabled", "d.txt"}) Files.createFile(directory.resolve(name));
        Files.createDirectory(directory.resolve("folder.jar"));
        // Minecraft and the mod loader count too
        assertEquals(4, TotalModsPlaceholder.count(directory, 0));
        // Mods can have other mods in them
        assertEquals(9, TotalModsPlaceholder.count(directory, 9));
        assertEquals(3, TotalModsPlaceholder.count(directory.resolve("missing"), 3));
    }

}
