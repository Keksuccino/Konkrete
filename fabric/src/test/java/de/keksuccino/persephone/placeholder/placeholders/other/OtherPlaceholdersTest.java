package de.keksuccino.persephone.placeholder.placeholders.other;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class OtherPlaceholdersTest {

    @Test
    void textHeightCountsAllKindsOfLineBreaks() {
        TextHeightPlaceholder placeholder = new TextHeightPlaceholder(() -> 9);
        String[] texts = {"", "a", "\n", "a%n%b", "a\\nb", "a\r\nb\rc\nd", "%n%%n%", "50%n", "\\", "%", "a\r\n"};
        int[] lines = {0, 1, 2, 2, 2, 4, 3, 1, 1, 1, 2};
        for (int i = 0; i < texts.length; i++) {
            assertEquals(Integer.toString(lines[i] * 9), placeholder.getReplacementFor(DeserializedPlaceholderString.of("text_height", "text", texts[i])), texts[i]);
        }
        assertNull(placeholder.getReplacementFor(DeserializedPlaceholderString.of("text_height")));
    }

    @Test
    void uptimeStartsWithTheRegistration() {
        AtomicLong nanos = new AtomicLong(-7L);
        UptimePlaceholder placeholder = new UptimePlaceholder(nanos::get);
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(100L));
        placeholder.onRegistered();
        nanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(2999L));
        assertEquals("2", placeholder.getReplacementFor(DeserializedPlaceholderString.of("uptime_duration")));
        assertEquals("2999", placeholder.getReplacementFor(DeserializedPlaceholderString.of("uptime_duration", "output_as_millis", "True")));
    }

    @Test
    void absolutePaths(@TempDir Path directory) throws IOException {
        Files.createFile(directory.resolve("a.txt"));
        String root = directory.toString().replace('\\', '/');
        AbsolutePathPlaceholder placeholder = new AbsolutePathPlaceholder(() -> directory);
        for (String path : new String[]{"a.txt", "/a.txt", root + "/a.txt"}) {
            assertEquals(root + "/a.txt", placeholder.getReplacementFor(DeserializedPlaceholderString.of("absolute_path", "short_path", path)));
        }
        // Paths that don't exist in the game directory are relative to the working directory
        assertEquals(new File("missing/b.txt").getAbsolutePath(), placeholder.getReplacementFor(DeserializedPlaceholderString.of("absolute_path", "short_path", "missing/b.txt")));
        assertNull(placeholder.getReplacementFor(DeserializedPlaceholderString.of("absolute_path")));
    }

}
