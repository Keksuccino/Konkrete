package de.keksuccino.persephone.placeholder.placeholders.other;

import de.keksuccino.persephone.file.UserPathResolver;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.AsyncValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class RandomTextPlaceholderTest {

    @TempDir
    private Path directory;
    private final AtomicLong nanos = new AtomicLong(-5L);
    private RandomTextPlaceholder placeholder;

    @BeforeEach
    void createPlaceholder() throws IOException {
        UserPathResolver resolver = UserPathResolver.forDirectory(this.directory).build();
        this.placeholder = new RandomTextPlaceholder(resolver::resolve, this.nanos::get);
    }

    private String replace(String... namesAndValues) {
        return this.placeholder.getReplacementFor(DeserializedPlaceholderString.of("randomtext", namesAndValues));
    }

    private void addSeconds(long seconds) {
        this.nanos.addAndGet(TimeUnit.SECONDS.toNanos(seconds));
    }

    @Test
    void keepsTheLineForTheInterval() {
        Set<String> lines = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            String line = this.replace("source", "a\\nb\\nc", "interval", " 5 ");
            this.addSeconds(4L);
            assertEquals(line, this.replace("source", "a\\nb\\nc", "interval", "5"));
            this.addSeconds(1L);
            lines.add(line);
        }
        assertEquals(Set.of("a", "b", "c"), lines);
    }

    @Test
    void neverChangesWithoutInterval() {
        for (String interval : new String[]{"0", "-3"}) {
            String source = "a\\nb\\nc\\nd\\ne" + interval;
            String line = this.replace("source", source, "interval", interval);
            for (int i = 0; i < 50; i++) {
                this.addSeconds(1000L);
                assertEquals(line, this.replace("source", source, "interval", interval));
            }
        }
        // Would be negative after converting it to another unit
        assertEquals("x", this.replace("source", "x", "interval", Long.toString(Long.MAX_VALUE)));
    }

    @Test
    void normalTextIsALine() {
        assertEquals("just text", this.replace("source", "just text"));
        assertEquals("just text", this.replace("path", "just text"));
        assertEquals("source wins", this.replace("path", "just text", "source", "source wins"));
        assertEquals("\\n", this.replace("source", "\\n"));
        assertEquals("", this.replace("source", ""));
        assertNull(this.replace("interval", "5"));
    }

    @Test
    void readsFiles() throws IOException {
        Files.writeString(this.directory.resolve("lines.TXT"), "only line\n");
        Files.writeString(this.directory.resolve("empty.txt"), "");
        assertEquals("", this.replace("source", " /lines.TXT "));
        assertEquals("only line", AsyncValues.await(() -> this.replace("source", " /lines.TXT "), text -> !text.isEmpty()));
        assertEquals("", this.replace("source", "empty.txt"));
        assertEquals("", this.replace("source", "../missing.txt"));
    }

}
