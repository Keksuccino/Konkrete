package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.sdl.SDLDialog;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Only checks the conversion of the settings, because real dialogs would open on the screen of the user.
 */
class NativeFileDialogTest {

    @TempDir
    Path directory;

    @Test
    void convertsExtensions() {
        assertEquals("png;jpg;tar.gz", NativeFileDialog.toPattern(List.of("png", ".jpg", "*.tar.gz")));
    }

    @Test
    void neverHidesFilesBecauseOfUnsupportedExtensions() {
        assertEquals("*", NativeFileDialog.toPattern(List.of()));
        for (String extension : List.of("", "*", "*.*", "image?.png", "sub/file.png", "c++", "a;b")) {
            assertEquals("*", NativeFileDialog.toPattern(List.of("png", extension)));
        }
    }

    @Test
    void startsInDirectoriesAndOnlySuggestsNamesWhenSaving() {
        String directoryLocation = this.directory + File.separator;
        Path file = this.directory.resolve("image.png");
        assertEquals(directoryLocation, NativeFileDialog.toLocation(this.directory, SDLDialog.SDL_FILEDIALOG_OPENFILE));
        assertEquals(directoryLocation, NativeFileDialog.toLocation(file, SDLDialog.SDL_FILEDIALOG_OPENFILE));
        assertEquals(directoryLocation, NativeFileDialog.toLocation(this.directory, SDLDialog.SDL_FILEDIALOG_SAVEFILE));
        assertEquals(file.toString(), NativeFileDialog.toLocation(file, SDLDialog.SDL_FILEDIALOG_SAVEFILE));
        assertEquals(this.directory.toString(), NativeFileDialog.toLocation(this.directory, SDLDialog.SDL_FILEDIALOG_OPENFOLDER));
    }

}
