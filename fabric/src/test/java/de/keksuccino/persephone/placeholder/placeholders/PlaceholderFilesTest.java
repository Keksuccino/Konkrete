package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.file.PathProtection;
import de.keksuccino.persephone.file.UserPathResolver;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.placeholders.advanced.FileInfoPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.JsonPlaceholder;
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

    @Test
    void placeholdersReadFilesFromBothDirectories() throws IOException {
        Files.writeString(this.game.resolve("a.json"), "{\"a\":\"game\"}");
        Files.writeString(this.directory.resolve("shared").resolve("a.json"), "{\"a\":\"minecraft\"}");
        PlaceholderFiles.setResolvers(new PlaceholderFiles.Resolvers(UserPathResolver.forDirectory(this.game).build(), this.resolver));
        try (FreshValuesScope ignored = FreshValuesScope.enter()) {
            JsonPlaceholder json = new JsonPlaceholder();
            assertEquals("game", json.getReplacementFor(DeserializedPlaceholderString.of("json", "source", "/a.json", "json_path", "$.a")));
            assertEquals("minecraft", json.getReplacementFor(DeserializedPlaceholderString.of("json", "source", ".minecraft/a.json", "json_path", "$.a")));
            FileInfoPlaceholder size = new FileInfoPlaceholder("file_size", "0", file -> Long.toString(Files.size(file)));
            assertEquals("12", size.getReplacementFor(DeserializedPlaceholderString.of("file_size", "path", "/a.json")));
            assertEquals("17", size.getReplacementFor(DeserializedPlaceholderString.of("file_size", "path", ".minecraft/a.json")));
        } finally {
            PlaceholderFiles.setResolvers(null);
        }
    }

}
