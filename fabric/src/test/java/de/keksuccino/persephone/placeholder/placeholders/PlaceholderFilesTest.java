package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.file.PathProtection;
import de.keksuccino.persephone.file.UserPathResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PlaceholderFilesTest {

    @TempDir
    private Path directory;
    private Path game;
    private UserPathResolver resolver;

    @BeforeEach
    void createDirectories() throws IOException {
        this.game = Files.createDirectory(this.directory.resolve("game"));
        Path shared = Files.createDirectory(this.directory.resolve("shared"));
        this.resolver = UserPathResolver.forDirectory(this.game).addDirectory(".minecraft", shared).protection(PathProtection.MINECRAFT).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"config/a.txt", "/config/a.txt", "config\\a.txt", "//../config/a..txt/../a.txt"})
    void onlyAcceptsPathsWithoutParentDirectories(String path) throws IOException {
        if (path.contains("..")) {
            assertThrows(SecurityException.class, () -> PlaceholderFiles.resolve(this.resolver, path));
        } else {
            assertEquals(this.game.toAbsolutePath().normalize().resolve("config/a.txt"), PlaceholderFiles.resolve(this.resolver, path).path());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"..", "../secret.txt", "config/../options.txt", "config/..", "config\\..\\options.txt", ".minecraft/../secret.txt", "C:/secret.txt", "//server/share/secret.txt", "bin/library.txt", ".fabric/a.txt"})
    void rejectsEverythingThatCouldLeadOutOrIsProtected(String path) {
        assertThrows(SecurityException.class, () -> PlaceholderFiles.resolve(this.resolver, path));
    }

    @Test
    void dotsInNamesAreFine() throws IOException {
        assertEquals("a..b.txt", PlaceholderFiles.resolve(this.resolver, "config/a..b.txt").path().getFileName().toString());
        assertEquals("...", PlaceholderFiles.resolve(this.resolver, "config/...").path().getFileName().toString());
    }

}
