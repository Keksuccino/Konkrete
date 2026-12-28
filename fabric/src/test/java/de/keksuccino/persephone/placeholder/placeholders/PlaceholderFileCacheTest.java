package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.file.UserPathResolver;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class PlaceholderFileCacheTest {

    @TempDir
    private Path directory;
    private final AtomicInteger reads = new AtomicInteger();
    private volatile boolean failing = false;
    private PlaceholderFileCache<String> cache;

    @BeforeEach
    void createCache() throws IOException {
        UserPathResolver resolver = UserPathResolver.forDirectory(this.directory).build();
        this.cache = new PlaceholderFileCache<>("PlaceholderFileCacheTest", path -> PlaceholderFiles.resolve(resolver, path), file -> {
            this.reads.incrementAndGet();
            if (this.failing) throw new IOException("Expected test failure");
            return Files.readString(file);
        }, "missing");
    }

    private String awaitLoaded(String path) {
        return AsyncValues.await(() -> this.cache.get(path), Objects::nonNull);
    }

    private String getInScript(String path) {
        try (FreshValuesScope ignored = FreshValuesScope.enter()) {
            return this.cache.getFresh(path);
        }
    }

    @Test
    void loadsInTheBackground() throws IOException {
        Files.writeString(this.directory.resolve("a.txt"), "one");
        assertNull(this.cache.getFresh("a.txt"));
        assertEquals("one", this.awaitLoaded("a.txt"));
        assertEquals("one", this.cache.getFresh("a.txt"));
    }

    @Test
    void scriptsAlwaysGetTheCurrentContent() throws IOException {
        Path file = Files.writeString(this.directory.resolve("a.txt"), "one");
        assertEquals("one", this.getInScript("a.txt"));
        // Has the same size, so only the modification time is different, which can be too inaccurate to notice it
        Files.writeString(file, "two");
        assertEquals("two", this.getInScript("a.txt"));
        Files.delete(file);
        assertEquals("missing", this.getInScript("a.txt"));
    }

    @Test
    void unchangedFilesOnlyGetReadOnce() throws IOException {
        Path file = Files.writeString(this.directory.resolve("a.txt"), "one");
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(Duration.ofHours(1L))));
        this.awaitLoaded("a.txt");
        for (int i = 0; i < 10; i++) assertEquals("one", this.getInScript("a.txt"));
        assertEquals(1, this.reads.get());
        Files.writeString(file, "changed");
        assertEquals("changed", this.getInScript("a.txt"));
    }

    @Test
    void missingAndForbiddenFilesHaveTheSameValue() throws IOException {
        Files.createDirectory(this.directory.resolve("folder"));
        for (String path : new String[]{"a.txt", "folder", "", "../a.txt", "bad\0path"}) assertEquals("missing", this.getInScript(path), path);
        assertEquals("missing", this.awaitLoaded("a.txt"));
        assertEquals(0, this.reads.get());
    }

    @Test
    void failuresAreNoValue() throws IOException {
        Files.writeString(this.directory.resolve("a.txt"), "one");
        this.failing = true;
        assertNull(this.getInScript("a.txt"));
        this.failing = false;
        assertEquals("one", this.getInScript("a.txt"));
    }

}
