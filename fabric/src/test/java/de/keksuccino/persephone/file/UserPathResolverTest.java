package de.keksuccino.persephone.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.file.Files;
import java.nio.file.Path;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ConfinedPathResolverTest} has the tests for links and child paths, because this resolver leaves them to that class.
 */
class UserPathResolverTest {

    @TempDir
    Path directory;
    private Path game;
    private Path shared;
    private UserPathResolver resolver;

    @BeforeEach
    void createResolver() throws Exception {
        this.game = Files.createDirectory(this.directory.resolve("game"));
        this.shared = Files.createDirectory(this.directory.resolve("shared-files"));
        this.resolver = UserPathResolver.forDirectory(this.game).addDirectory("shared", this.shared).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"config/file.txt", "/config/file.txt", "config\\file.txt", "\\config\\file.txt", "./config//file.txt", "/config/other/../file.txt"})
    void resolvesPathsInTheDefaultDirectory(String userPath) throws Exception {
        UserPathResolver.ResolvedPath path = this.resolver.resolve(userPath);
        assertEquals(this.game.resolve("config/file.txt"), path.path());
        assertEquals(this.game, path.rootPath());
        assertNull(path.prefix());
        assertEquals("/config/file.txt", path.toUserPath());
    }

    @ParameterizedTest
    @ValueSource(strings = {"shared/sub/file.txt", "shared\\sub\\file.txt", "shared//sub/file.txt"})
    void resolvesPathsWithPrefix(String userPath) throws Exception {
        UserPathResolver.ResolvedPath path = this.resolver.resolve(userPath);
        assertEquals(this.shared.resolve("sub/file.txt"), path.path());
        assertEquals("shared", path.prefix());
        assertEquals("shared/sub/file.txt", path.toUserPath());
        assertEquals("shared/sub/other.txt", path.resolveSingleComponentSibling("other.txt").toUserPath());
    }

    @Test
    void onlyTheExactPrefixCounts() throws Exception {
        assertEquals(this.game.resolve("shared/file.txt"), this.resolver.resolve("/shared/file.txt").path());
        assertEquals(this.game.resolve("shared-files/file.txt"), this.resolver.resolve("shared-files/file.txt").path());
        assertEquals(this.shared, this.resolver.resolve("shared").path());
    }

    @Test
    void acceptsCompletePathsInTheDirectories() throws Exception {
        assertEquals("/config/file.txt", this.resolver.resolve(this.game.resolve("config/file.txt").toString()).toUserPath());
        assertEquals("shared/file.txt", this.resolver.resolve(this.shared.resolve("file.txt").toString()).toUserPath());
    }

    @Test
    void acceptsCompletePathsWithResolvedLinks() throws Exception {
        Path link = this.directory.resolve("links/game");
        Files.createDirectory(link.getParent());
        createLinkOrSkip(link, this.game);
        UserPathResolver linkedResolver = UserPathResolver.forDirectory(link).build();
        Path realFile = this.game.toRealPath().resolve("file.txt");
        assertEquals(link.resolve("file.txt"), linkedResolver.resolve(realFile.toString()).path());
        assertEquals("/file.txt", linkedResolver.toUserPath(realFile));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../file.txt", "..\\file.txt", "/config/../../file.txt", "shared/../file.txt", "shared/../../file.txt", "C:\\file.txt", "C:file.txt", "/C:/file.txt", "shared/C:/file.txt", "//server/file.txt", "\\\\server\\file.txt"})
    void rejectsPathsThatLeadOut(String userPath) {
        assertThrows(SecurityException.class, () -> this.resolver.resolve(userPath));
    }

    @Test
    void rejectsCompletePathsNextToTheDirectories() {
        assertThrows(SecurityException.class, () -> this.resolver.resolve(this.directory.resolve("game-backup/file.txt").toString()));
        assertThrows(SecurityException.class, () -> this.resolver.resolve(this.directory.resolve("other.txt").toString()));
        assertEquals(PathUtils.toPortableString(this.directory.resolve("other.txt")), this.resolver.toUserPath(this.directory.resolve("other.txt")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", ".", "config/..", "shared", "shared/", "shared/sub/.."})
    void recognizesTheDirectoriesThemselves(String userPath) throws Exception {
        UserPathResolver.ResolvedPath path = this.resolver.resolve(userPath);
        assertTrue(path.isRoot());
        assertThrows(SecurityException.class, path::requireDescendant);
    }

    @Test
    void onlyRelocatableDirectoriesCanLeadOut() throws Exception {
        Path outside = Files.createDirectories(this.directory.resolve("outside/mymod"));
        Files.createDirectory(this.game.resolve("config"));
        createLinkOrSkip(this.game.resolve("config/mymod"), outside);
        createLinkOrSkip(this.shared.resolve("mymod"), outside);
        UserPathResolver relocatable = UserPathResolver.forDirectory(this.game).addDirectory("shared", this.shared).relocatable("config/mymod").build();
        assertEquals(this.game.resolve("config/mymod/file.txt"), relocatable.resolve("config/mymod/file.txt").revalidate());
        assertThrows(SecurityException.class, () -> relocatable.resolve("shared/mymod/file.txt"));
        assertThrows(SecurityException.class, () -> this.resolver.resolve("config/mymod/file.txt"));
    }

    @Test
    void noticesLinksThatGetCreatedLater() throws Exception {
        UserPathResolver.ResolvedPath path = this.resolver.resolve("future/file.txt");
        createLinkOrSkip(this.game.resolve("future"), this.shared);
        assertThrows(SecurityException.class, path::revalidate);
        assertThrows(SecurityException.class, path::requireChangeAccess);
        assertThrows(SecurityException.class, path::requireCreateAccess);
    }

    @Test
    void renamingStaysInTheSameDirectory() throws Exception {
        UserPathResolver.ResolvedPath path = this.resolver.resolve("config/file.txt");
        assertDoesNotThrow(() -> path.requireRenameAccess(path.resolveSingleComponentSibling("other.exe")));
        assertThrows(IllegalArgumentException.class, () -> path.requireRenameAccess(this.resolver.resolve("other/file.txt")));
    }

}
