package de.keksuccino.persephone.level;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LastLevelStoreTest {

    private static final LastLevel WORLD = new LastLevel(false, "/games/saves/My World 1.0");
    private static final LastLevel SERVER = new LastLevel(true, "mc.example.com");

    @TempDir
    private Path directory;

    @Test
    void nothingGetsWrittenUntilSomethingAsks() {
        LastLevelStore store = this.createStore();
        store.onJoining(WORLD);
        assertFalse(Files.exists(this.file()));

        assertEquals(WORLD, store.get());
        assertTrue(Files.exists(this.file()));
    }

    @Test
    void levelSurvivesRestartsAndStaysUpToDate() {
        LastLevelStore firstStart = this.createStore();
        assertNull(firstStart.get());
        firstStart.onJoining(WORLD);

        // Nothing asks for it in the second start, but the third one still needs the right one
        this.createStore().onJoining(SERVER);

        assertEquals(SERVER, this.createStore().get());
    }

    @Test
    void levelsThatGetSetReplaceTheSavedOne() {
        this.createStore().set(WORLD);
        LastLevelStore store = this.createStore();
        store.set(SERVER);

        assertEquals(SERVER, store.get());
        assertEquals(SERVER, this.createStore().get());
    }

    @Test
    void brokenFilesCountAsUnknown() throws IOException {
        for (String content : new String[]{"", "{", "[]", "{\"isServer\":true}"}) {
            Files.writeString(this.file(), content);
            LastLevelStore store = this.createStore();
            assertNull(store.get(), content);

            store.onJoining(WORLD);
            assertEquals(WORLD, this.createStore().get());
        }
    }

    @Test
    void shortLocationIsTheFolderOrTheAddress() {
        assertEquals("My World 1.0", WORLD.shortLocation());
        assertEquals("mc.example.com", SERVER.shortLocation());
        assertEquals("My World", LastLevel.local(this.directory.resolve("saves").resolve("My World").resolve(".")).shortLocation());
    }

    @NotNull
    private LastLevelStore createStore() {
        return new LastLevelStore(this.file(), Runnable::run);
    }

    @NotNull
    private Path file() {
        return this.directory.resolve("last_level.json");
    }

}
