package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static de.keksuccino.persephone.file.FileTestSupport.createLinkOrSkip;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PathUtilsTest {

    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource({"image.PNG,image,PNG", "archive.tar.gz,archive.tar,gz", "README,README,''", ".gitignore,.gitignore,''", "dir.name/file,file,''", "C:\\dir.name\\file.txt,file,txt", "name.,name,''"})
    void splitsNamesAndExtensions(String fileName, String expectedName, String expectedExtension) {
        assertEquals(expectedName, PathUtils.getNameWithoutExtension(fileName));
        assertEquals(expectedExtension, PathUtils.getExtension(fileName));
    }

    @Test
    void checksExtensionsInAnyCase() {
        assertTrue(PathUtils.hasExtension("Image.PNG", "jpg", "png"));
        assertTrue(PathUtils.hasExtension("backup.tar.gz", ".TAR.GZ"));
        assertTrue(PathUtils.hasExtension(Path.of("some/image.png"), "png"));
        assertFalse(PathUtils.hasExtension("png", "png"));
        assertFalse(PathUtils.hasExtension("dir/.png", "png"));
        assertFalse(PathUtils.hasExtension("imagepng", "png"));
        assertFalse(PathUtils.hasExtension("image.png"));
    }

    @Test
    void changesExtensions() {
        assertEquals("dir.name/image.jpg", PathUtils.replaceExtension("dir.name/image.png", ".jpg"));
        assertEquals("dir.name/image.jpg", PathUtils.replaceExtension("dir.name/image", "jpg"));
        assertEquals("image", PathUtils.replaceExtension("image.png", ""));
        assertEquals("notes.txt.json", PathUtils.ensureExtension("notes.txt", "json"));
        assertEquals("notes.JSON", PathUtils.ensureExtension("notes.JSON", "json"));
        assertEquals(Path.of("dir/image.jpg"), PathUtils.replaceExtension(Path.of("dir/image.png"), "jpg"));
        assertEquals(Path.of("dir/image.png"), PathUtils.ensureExtension(Path.of("dir/image"), "png"));
    }

    @ParameterizedTest
    @CsvSource({"a/b\\c:d*e?.txt,a_b_c_d_e_.txt", "CON,_CON", "nul.txt,_nul.txt", "com1.tar.gz,_com1.tar.gz", "trailing. .,trailing", "..,_", "'',_"})
    void cleansFileNames(String fileName, String expected) {
        assertEquals(expected, PathUtils.sanitizeFileName(fileName));
        assertFalse(PathUtils.isValidFileName(fileName));
        assertTrue(PathUtils.isValidFileName(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"image.png", "Grüße 😀.txt", ".hidden", "console.txt", "COM10", "a..b"})
    void keepsValidFileNames(String fileName) {
        assertEquals(fileName, PathUtils.sanitizeFileName(fileName));
    }

    @Test
    void shortensLongFileNamesButKeepsTheirExtension() {
        String name = PathUtils.sanitizeFileName("😀".repeat(100) + ".png");
        assertTrue(name.endsWith("😀.png"));
        assertEquals(252, name.getBytes(StandardCharsets.UTF_8).length);
        assertEquals("a".repeat(255), PathUtils.sanitizeFileName("a".repeat(300)));
        assertEquals(255, PathUtils.sanitizeFileName("a." + "b".repeat(300)).length());
    }

    @Test
    void replacesBrokenSurrogatesButKeepsEmojis() {
        assertEquals("cut_.txt", PathUtils.sanitizeFileName("cut\uD83D.txt"));
        assertEquals("_cut", PathUtils.sanitizeFileName("\uDE00cut"));
    }

    @Test
    void backslashesInRealFileNamesAreNoSeparators() {
        assumeTrue(File.separatorChar == '/', "Backslashes are separators on this system");
        Path file = Path.of("dir/a\\b.txt");
        assertEquals("a\\b", PathUtils.getNameWithoutExtension(file));
        assertEquals("a\\b.png", PathUtils.replaceExtension(file, "png").getFileName().toString());
        assertEquals("dir/a\\b.txt", PathUtils.toPortableString(file));
    }

    @Test
    void createsPortableRelativePaths() {
        Path base = this.directory.resolve("base");
        assertEquals("sub/file.txt", PathUtils.getRelativePath(base, base.resolve("sub").resolve("x").resolve("..").resolve("file.txt")));
        assertEquals("", PathUtils.getRelativePath(base, base));
        assertNull(PathUtils.getRelativePath(base, this.directory.resolve("base-backup/file.txt")));
        assertEquals("a/b/c", PathUtils.normalizeSeparators("a\\b/c"));
        assertEquals("a/b", PathUtils.toPortableString(Path.of("a", "b")));
    }

    @Test
    void knowsWhatReallyIsInsideADirectory() throws Exception {
        Path root = Files.createDirectory(this.directory.resolve("root"));
        Path outside = Files.createDirectories(this.directory.resolve("outside/deep"));
        createLinkOrSkip(root.resolve("link"), outside);
        Files.createFile(this.directory.resolve("outside/secret.txt"));
        // The system follows the link before it goes up, so these are "outside/secret.txt" and "outside/new.txt"
        assertFalse(PathUtils.isInside(root, root.resolve("link/../secret.txt")));
        assertFalse(PathUtils.isInside(root, root.resolve("link/../new.txt")));
        assertTrue(PathUtils.isInside(root, root));
        assertTrue(PathUtils.isInside(root, root.resolve("missing/file.txt")));
        assertTrue(PathUtils.isInside(outside, root.resolve("link/file.txt")));
        assertFalse(PathUtils.isInside(root, root.resolve("link/file.txt")));
        assertFalse(PathUtils.isInside(root, root.resolve("../outside")));
        assertEquals(root.resolve("sub/file.txt"), PathUtils.resolveInside(root, "sub\\file.txt"));
        assertThrows(SecurityException.class, () -> PathUtils.resolveInside(root, "../outside"));
        assertThrows(SecurityException.class, () -> PathUtils.resolveInside(root, "link/file.txt"));
    }

}
