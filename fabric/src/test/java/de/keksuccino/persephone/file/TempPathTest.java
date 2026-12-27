package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class TempPathTest {

    @TempDir
    Path directory;

    @Test
    void deletesFilesAndDirectoriesWhenClosed() throws Exception {
        Path parent = this.directory.resolve("temp/files");
        try (TempPath file = TempPath.copyOf(new ByteArrayInputStream("abc".getBytes()), parent, "video_", ".mp4"); TempPath folder = TempPath.createDirectory(parent, "folder_")) {
            assertEquals("abc", Files.readString(file.path()));
            assertTrue(file.path().getFileName().toString().matches("video_.+\\.mp4"));
            writeFile(folder.path().resolve("sub/file.txt"), "");
        }
        assertEquals(List.of(), tree(parent));
    }

    @Test
    void failedCopiesLeaveNothingBehind() throws Exception {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("simulated");
            }
        };
        assertThrows(IOException.class, () -> TempPath.copyOf(broken, this.directory, "a", "b"));
        assertEquals(List.of(), tree(this.directory));
    }

    @Test
    void deletesEverythingThatIsLeftOnExit() throws Exception {
        TempPath.createFile(this.directory, "never_closed_", ".tmp");
        TempPath.deleteOnExit(writeFile(this.directory.resolve("folder/file.txt"), "").getParent());
        // The shutdown hook calls this
        TempPath.deleteAll();
        assertEquals(List.of(), tree(this.directory));
    }

    @Test
    void channelsDeleteTheirFileThemselves() throws Exception {
        try (FileChannel channel = TempPath.openChannel(this.directory.resolve("channels"), "video_")) {
            channel.write(ByteBuffer.wrap(new byte[] {1, 2, 3}));
            ByteBuffer content = ByteBuffer.allocate(2);
            channel.read(content, 1L);
            assertArrayEquals(new byte[] {2, 3}, content.array());
        }
        assertEquals(List.of(), tree(this.directory.resolve("channels")));
    }

}
