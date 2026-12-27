package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class FileTypeRulesTest {

    @TempDir
    Path directory;

    @ParameterizedTest
    @ValueSource(strings = {"image.png", "photo.JPG", "track.ogg", "clip.mp4", "config.json", "latest.log", "notes.txt."})
    void opensHarmlessFiles(String name) {
        assertTrue(FileTypeRules.isOpenableFileName(name));
        assertFalse(FileTypeRules.isProgramName(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"program.exe", "SCRIPT.CMD", "script.cmd. .", ".exe", "mod.jar", "libexample.so.1.2", "script.vb\u017F", "image.p\u0131f", "ru\u200Bn.s\u200Bh", "Game.app", "link.url", "macros.xlsm"})
    void recognizesProgramsInAnySpelling(String name) {
        assertTrue(FileTypeRules.isProgramName(name));
        assertFalse(FileTypeRules.isOpenableFileName(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"page.html", "image.svg", "archive.zip", "mod.jar.disabled", "README", ".hidden", "jar"})
    void unknownFilesAreNeitherOpenableNorPrograms(String name) {
        assertFalse(FileTypeRules.isOpenableFileName(name));
        assertFalse(FileTypeRules.isProgramName(name));
    }

    @Test
    void opensDirectoriesButNoAppBundlesOrShellObjects() throws Exception {
        writeFile(this.directory.resolve("innocent/Contents/Info.plist"), "");
        for (String name : List.of("screenshots", "1.21.11", "Game.app", "folder.{645FF040-5081-101B-9F08-00AA002F954E}")) {
            Files.createDirectory(this.directory.resolve(name));
        }
        assertTrue(FileTypeRules.isOpenableDirectory(this.directory.resolve("screenshots")));
        assertTrue(FileTypeRules.isOpenableDirectory(this.directory.resolve("1.21.11")));
        assertFalse(FileTypeRules.isOpenableDirectory(this.directory.resolve("Game.app")));
        assertFalse(FileTypeRules.isOpenableDirectory(this.directory.resolve("innocent")));
        assertFalse(FileTypeRules.isOpenableDirectory(this.directory.resolve("folder.{645FF040-5081-101B-9F08-00AA002F954E}")));
    }

    @Test
    void theOpenerChecksWhatLinksLeadTo() throws Exception {
        Path program = writeFile(this.directory.resolve("program.sh"), "");
        Path text = writeFile(this.directory.resolve("text.txt"), "");
        Path disguised = this.directory.resolve("image.png");
        createLinkOrSkip(disguised, program);
        assertEquals(text.toRealPath(), FileOpener.requireOpenable(text));
        assertEquals(this.directory.toRealPath(), FileOpener.requireOpenable(this.directory));
        assertThrows(FileOpener.UnsafeFileException.class, () -> FileOpener.requireOpenable(program));
        assertThrows(FileOpener.UnsafeFileException.class, () -> FileOpener.requireOpenable(disguised));
        assertThrows(NoSuchFileException.class, () -> FileOpener.requireOpenable(this.directory.resolve("missing.txt")));
    }

}
