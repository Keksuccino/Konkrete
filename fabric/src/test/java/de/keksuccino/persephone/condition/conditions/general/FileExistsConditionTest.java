package de.keksuccino.persephone.condition.conditions.general;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.file.UserPathResolver;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.placeholders.AsyncValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class FileExistsConditionTest {

    @TempDir
    private Path directory;
    private static final Duration FORGET_AFTER = Duration.ofMillis(300L);

    private final AtomicInteger driveAccesses = new AtomicInteger();
    private FileExistsCondition condition;

    @BeforeEach
    void createCondition() throws IOException {
        Files.writeString(Files.createDirectory(this.directory.resolve("folder")).resolve("file.txt"), "text");
        UserPathResolver resolver = UserPathResolver.forDirectory(this.directory.resolve("folder")).build();
        this.condition = new FileExistsCondition(path -> {
            this.driveAccesses.incrementAndGet();
            return resolver.resolve(path);
        }, FORGET_AFTER);
    }

    private boolean isMet(String path) {
        return this.condition.isMet(new ParameterValues(Map.of("path", path)), ConditionContext.DEFAULT);
    }

    private boolean isMetNow(String path) {
        try (FreshValuesScope ignored = FreshValuesScope.enter()) {
            return this.isMet(path);
        }
    }

    @Test
    void findsFilesAndDirectories() throws IOException {
        Files.createDirectory(this.directory.resolve("folder/inner"));
        assertTrue(this.isMetNow("file.txt"));
        assertTrue(this.isMetNow(" /file.txt "));
        assertTrue(this.isMetNow("inner"));
        assertFalse(this.isMetNow("other.txt"));
    }

    @Test
    void neverTellsAnythingAboutOtherPlaces() throws IOException {
        Files.writeString(this.directory.resolve("outside.txt"), "text");
        for (String path : new String[]{"", "  ", "../outside.txt", this.directory.resolve("outside.txt").toString(), "bad\0path"}) assertFalse(this.isMetNow(path), path);
    }

    @Test
    void firstCheckAlreadyKnowsTheResult() {
        assertTrue(this.isMet("file.txt"));
        assertFalse(this.isMet("other.txt"));
    }

    /** The result from before the break is wrong, so it must not come back, not even for a moment. */
    @Test
    void firstCheckAfterABreakLooksAgain() throws Exception {
        while (true) {
            // The condition only knows the result after the background thread is done
            int accesses = this.driveAccesses.get();
            assertTrue(this.isMet("file.txt"));
            if (this.driveAccesses.get() == accesses) break;
            Thread.sleep(1L);
        }
        Files.delete(this.directory.resolve("folder/file.txt"));
        Thread.sleep(FORGET_AFTER.toMillis() + 50L);
        assertFalse(this.isMet("file.txt"));
    }

    @Test
    void checksEveryFrameDontAccessTheDrive() {
        // Until the background thread is done, every check looks at the drive itself
        AsyncValues.await(() -> {
            int accesses = this.driveAccesses.get();
            this.isMet("file.txt");
            return this.driveAccesses.get() == accesses;
        }, cached -> cached);
        int accesses = this.driveAccesses.get();
        for (int i = 0; i < 1000; i++) assertTrue(this.isMet("file.txt"));
        // It gets refreshed about once per second
        assertTrue((this.driveAccesses.get() - accesses) < 100);
    }

    @Test
    void freshValuesSeeChangesRightAway() throws IOException {
        assertTrue(this.isMetNow("file.txt"));
        Files.delete(this.directory.resolve("folder/file.txt"));
        assertFalse(this.isMetNow("file.txt"));
    }

}
