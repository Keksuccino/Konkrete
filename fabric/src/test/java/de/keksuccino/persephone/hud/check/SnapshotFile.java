package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * One saved snapshot in {@code fabric/src/test/resources/hud}.<br>
 * The current state always gets written to {@code fabric/build/hud} too, so both files can be compared.
 */
final class SnapshotFile {

    /** Gradle runs the tests in the folder of the fabric module. */
    private static final Path SAVED_FOLDER = Path.of("src/test/resources/hud");
    private static final Path CURRENT_FOLDER = Path.of("build/hud");
    /** Set by the Gradle task {@code updateHudSnapshots}, which accepts the current state as the right one. */
    private static final boolean UPDATE = Boolean.getBoolean("persephone.test.update_hud_snapshots");
    private static final String COMMENT = "# ";

    private final Path saved;
    private final Path current;
    private final String version;

    /**
     * @param name The name of the file.
     * @param version The current version of the game or API, like {@code Minecraft 26.4}.
     * @param content The current state.
     */
    SnapshotFile(@NotNull String name, @NotNull String version, @NotNull String content) {
        this.saved = SAVED_FOLDER.resolve(name);
        this.current = CURRENT_FOLDER.resolve(name);
        this.version = version;
        String text = COMMENT + version + "\n" + COMMENT + "Created by the Gradle task :fabric:updateHudSnapshots, don't edit it by hand. See TESTING_GUIDELINES.md.\n\n" + content;
        write(this.current, text);
        if (UPDATE) write(this.saved, text);
    }

    private static void write(@NotNull Path file, @NotNull String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Loads the content that somebody accepted last. */
    @NotNull
    String load() {
        try {
            if (!Files.exists(this.saved)) throw new AssertionError("There is no saved snapshot yet. Create it with: sh gradlew :fabric:updateHudSnapshots");
            return Files.readString(this.saved);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Gets both versions for a message, like {@code from Minecraft 26.3 to Minecraft 26.4}. */
    @NotNull
    String versions() {
        return "from " + this.load().lines().findFirst().orElse("?").replace(COMMENT, "") + " to " + this.version;
    }

    /** What the developer has to do after looking at the changes. */
    @NotNull
    String nextSteps() {
        return """

                WHAT TO DO
                  1. Go through the list above and adjust VanillaHudMap and the mixins of the HUD if needed.
                  2. Save the new state: sh gradlew :fabric:updateHudSnapshots
                  3. Commit the snapshot together with the adjusted code.
                  Saved: %s
                  Now: %s
                """.formatted(this.saved.toAbsolutePath().normalize(), this.current.toAbsolutePath().normalize());
    }

}
