package de.keksuccino.persephone.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class FileFinderTest {

    @TempDir
    Path directory;
    private Path root;

    @BeforeEach
    void createFiles() throws Exception {
        this.root = this.directory.resolve("root");
        writeFile(this.root.resolve("file10.txt"), "1");
        writeFile(this.root.resolve("file2.TXT"), "333");
        writeFile(this.root.resolve("image.png"), "22");
        writeFile(this.root.resolve("1.21/deep/Tool.exe"), "");
        writeFile(this.root.resolve("1.21/notes.txt"), "");
    }

    @Test
    void listsOnlyTheDirectoryItself() throws Exception {
        assertEquals(List.of("1.21", "file2.TXT", "file10.txt", "image.png"), names(FileFinder.listEntries(this.root)));
        assertEquals(List.of("file2.TXT", "file10.txt", "image.png"), names(FileFinder.listFiles(this.root)));
        assertEquals(List.of("file2.TXT", "file10.txt"), names(FileFinder.listFiles(this.root, "txt")));
        assertEquals(List.of("1.21"), names(FileFinder.listDirectories(this.root)));
        assertEquals(List.of("1.21", "file2", "file10", "image"), FileFinder.listNames(this.root, false));
        assertEquals(List.of("1.21", "file2.TXT", "file10.txt", "image.png"), FileFinder.listNames(this.root, true));
    }

    @Test
    void searchesSubdirectories() throws Exception {
        assertEquals(List.of("notes.txt", "file2.TXT", "file10.txt"), names(FileFinder.findFiles(this.root, "txt")));
        assertEquals(List.of("notes.txt"), names(FileFinder.findFiles(this.root, 2, path -> path.getParent().endsWith("1.21"))));
        assertEquals(5, FileFinder.findFiles(this.root).size());
        assertEquals(4, FileFinder.findFiles(this.root, 2, path -> true).size());
        assertEquals(this.root.resolve("1.21/deep/Tool.exe"), FileFinder.findFile(this.root, "tool.EXE"));
        assertNull(FileFinder.findFile(this.root, "deep"));
    }

    @Test
    void missingDirectoriesAreEmpty() throws Exception {
        assertEquals(List.of(), FileFinder.listEntries(this.root.resolve("missing")));
        assertEquals(List.of(), FileFinder.findFiles(this.root.resolve("image.png")));
        assertNull(FileFinder.findFile(this.root.resolve("missing"), "file"));
    }

    @Test
    void includesLinksButNeverGoesIntoThem() throws Exception {
        createLinkOrSkip(this.root.resolve("loop"), this.root);
        createLinkOrSkip(this.root.resolve("linked.txt"), this.root.resolve("image.png"));
        createLinkOrSkip(this.root.resolve("broken.txt"), this.root.resolve("missing"));
        assertEquals(List.of("1.21", "loop"), names(FileFinder.listDirectories(this.root)));
        assertEquals(List.of("notes.txt", "file2.TXT", "file10.txt", "linked.txt"), names(FileFinder.findFiles(this.root, "txt")));
    }

    @Test
    void keepsTheRequestedPathForLinkedDirectories() throws Exception {
        Path link = this.directory.resolve("link");
        createLinkOrSkip(link, this.root);
        assertEquals(link.resolve("image.png"), FileFinder.findFile(link, "image.png"));
        assertEquals(link.resolve("1.21"), FileFinder.listEntries(link).getFirst());
    }

    @Test
    void sortsByNameDateAndSize() throws Exception {
        List<Path> files = FileFinder.findFiles(this.root, 1, path -> true);
        for (int i = 0; i < files.size(); i++) {
            Files.setLastModifiedTime(files.get(i), FileTime.fromMillis(1_000_000L * (i + 1)));
        }
        FileFinder.sortByLastModified(files, true);
        assertEquals(List.of("image.png", "file10.txt", "file2.TXT"), names(files));
        FileFinder.sortBySize(files, true);
        assertEquals(List.of("file2.TXT", "image.png", "file10.txt"), names(files));
        FileFinder.sortBySize(files, false);
        assertEquals(List.of("file10.txt", "image.png", "file2.TXT"), names(files));
        FileFinder.sortByName(files);
        assertEquals(List.of("file2.TXT", "file10.txt", "image.png"), names(files));
    }

    @Test
    void naturalOrderIsConsistent() {
        List<String> expected = List.of("", "1", "01", "2", "10", "99999999999999999999998", "99999999999999999999999", "a", "a.txt", "a 1", "A1", "a1", "a01b", "a2", "a10", "B", "b", "ü").stream().sorted(FileFinder.NATURAL_ORDER).toList();
        assertTrue(expected.indexOf("a2") < expected.indexOf("a10"));
        assertTrue(expected.indexOf("a10") < expected.indexOf("B"));
        assertTrue(expected.indexOf("99999999999999999999998") < expected.indexOf("99999999999999999999999"));
        assertNotEquals(0, FileFinder.NATURAL_ORDER.compare("a1", "A1"));
        assertNotEquals(0, FileFinder.NATURAL_ORDER.compare("1", "01"));
        Random random = new Random(1L);
        for (int i = 0; i < 100; i++) {
            List<String> shuffled = new ArrayList<>(expected);
            Collections.shuffle(shuffled, random);
            shuffled.sort(FileFinder.NATURAL_ORDER);
            assertEquals(expected, shuffled);
        }
    }

    private static List<String> names(List<Path> paths) {
        return paths.stream().map(path -> path.getFileName().toString()).toList();
    }

}
