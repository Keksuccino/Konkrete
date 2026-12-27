package de.keksuccino.persephone.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static de.keksuccino.persephone.file.FileTestSupport.createLinkOrSkip;
import static org.junit.jupiter.api.Assertions.*;

class ConfinedPathResolverTest {

    @TempDir
    Path directory;
    private Path root;
    private Path outside;

    @BeforeEach
    void createDirectories() throws Exception {
        this.root = Files.createDirectory(this.directory.resolve("root"));
        this.outside = Files.createDirectory(this.directory.resolve("outside"));
    }

    @Test
    void resolvesExistingAndMissingPathsInsideTheRoot() throws Exception {
        Path file = Files.createFile(Files.createDirectory(this.root.resolve("sub")).resolve("file.txt"));
        ConfinedPathResolver resolver = ConfinedPathResolver.create(this.root);
        ConfinedPathResolver.ResolvedPath sub = resolver.resolve(this.root.resolve("sub"));
        assertTrue(resolver.resolve(this.root).isRoot());
        assertEquals(file, resolver.resolve(file).revalidate());
        assertEquals(this.root.resolve("new/deep/file.txt"), resolver.resolve(this.root.resolve("new/deep/file.txt")).revalidate());
        assertEquals(file, sub.resolveSingleComponentChild("file.txt").path());
        assertEquals(this.root.resolve("other"), sub.resolveSingleComponentSibling("other").path());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".", "..", "../outside", "sub/../../outside", "..\\outside", "/absolute", "\\absolute", "C:\\absolute", "c:relative"})
    void rejectsChildPathsThatAreNotInside(String path) throws Exception {
        ConfinedPathResolver.ResolvedPath resolvedRoot = ConfinedPathResolver.create(this.root).resolve(this.root);
        assertThrows(SecurityException.class, () -> resolvedRoot.resolveRelativeChild(path));
        assertThrows(SecurityException.class, () -> resolvedRoot.resolveSingleComponentChild(path));
    }

    @Test
    void rejectsOtherPathsOutsideTheRoot() throws Exception {
        ConfinedPathResolver resolver = ConfinedPathResolver.create(this.root);
        ConfinedPathResolver.ResolvedPath resolvedRoot = resolver.resolve(this.root);
        assertThrows(SecurityException.class, () -> resolver.resolve(this.root.resolve("../outside/file.txt")));
        assertThrows(SecurityException.class, () -> resolver.resolve(this.directory.resolve("root-backup")));
        assertThrows(SecurityException.class, () -> resolvedRoot.resolveSingleComponentChild("a/b"));
        assertThrows(SecurityException.class, () -> resolvedRoot.resolveSingleComponentSibling("outside"));
        assertThrows(SecurityException.class, resolvedRoot::requireDescendant);
    }

    @Test
    void followsLinksOnlyInsideTheRoot() throws Exception {
        Path sub = Files.createDirectory(this.root.resolve("sub"));
        createLinkOrSkip(this.root.resolve("inside"), sub);
        createLinkOrSkip(this.root.resolve("escaping"), this.outside);
        createLinkOrSkip(this.root.resolve("broken"), this.outside.resolve("missing"));
        ConfinedPathResolver resolver = ConfinedPathResolver.create(this.root);
        assertEquals(sub.toRealPath().resolve("file.txt"), resolver.resolve(this.root.resolve("inside/file.txt")).realPath());
        assertThrows(SecurityException.class, () -> resolver.resolve(this.root.resolve("escaping")));
        assertThrows(SecurityException.class, () -> resolver.resolve(this.root.resolve("escaping/new/file.txt")));
        assertThrows(IOException.class, () -> resolver.resolve(this.root.resolve("broken")));
        assertThrows(IOException.class, () -> resolver.resolve(this.root.resolve("broken/file.txt")));
    }

    @Test
    void noticesLinksThatChangeAfterResolving() throws Exception {
        Path rootLink = this.directory.resolve("root-link");
        createLinkOrSkip(rootLink, this.root);
        ConfinedPathResolver.ResolvedPath future = ConfinedPathResolver.create(this.root).resolve(this.root.resolve("future/file.txt"));
        ConfinedPathResolver.ResolvedPath linked = ConfinedPathResolver.create(rootLink).resolve(rootLink.resolve("file.txt"));
        assertEquals(this.root.toRealPath().resolve("file.txt"), linked.realPath());
        Files.createSymbolicLink(this.root.resolve("future"), this.outside);
        Files.delete(rootLink);
        Files.createSymbolicLink(rootLink, this.outside);
        assertThrows(SecurityException.class, future::revalidate);
        assertThrows(SecurityException.class, linked::revalidate);
    }

    @Test
    void relocatableDirectoriesOnlyAllowTheirTargetAtCreation() throws Exception {
        Path relocated = Files.createDirectory(this.directory.resolve("relocated"));
        Path link = this.root.resolve("data");
        createLinkOrSkip(link, relocated);
        createLinkOrSkip(relocated.resolve("escaping"), this.outside);
        ConfinedPathResolver resolver = ConfinedPathResolver.create(this.root, List.of("data", "later"));
        ConfinedPathResolver.ResolvedPath resolved = resolver.resolve(link.resolve("new/file.txt"));
        assertThrows(SecurityException.class, () -> resolver.resolve(link.resolve("escaping/file.txt")));
        assertThrows(SecurityException.class, () -> resolver.resolve(relocated.resolve("file.txt")));
        assertThrows(SecurityException.class, () -> ConfinedPathResolver.create(this.root).resolve(link.resolve("file.txt")));
        Files.createSymbolicLink(this.root.resolve("later"), this.outside);
        Files.delete(link);
        Files.createSymbolicLink(link, this.outside);
        assertThrows(SecurityException.class, resolved::revalidate);
        assertThrows(SecurityException.class, () -> resolver.resolve(this.root.resolve("later/file.txt")));
    }

    @Test
    void relocatableDirectoriesMustBeInsideTheRoot() {
        for (String path : List.of("", "../outside", this.outside.toString())) {
            assertThrows(IllegalArgumentException.class, () -> ConfinedPathResolver.create(this.root, List.of(path)));
        }
    }

}
