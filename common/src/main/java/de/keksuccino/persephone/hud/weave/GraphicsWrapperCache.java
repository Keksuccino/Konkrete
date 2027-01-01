package de.keksuccino.persephone.hud.weave;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Remembers what {@link GraphicsWrapperScan} found in every JAR, because reading all classes of a big modpack takes more than a second. After that, only JARs that are new or different get scanned.
 *
 * <p>Every line of the file is {@code <size>,<last change>,<name of the JAR>|<wrapper>,<wrapper>}. If anything about the file is wrong, everything just gets scanned again.</p>
 */
final class GraphicsWrapperCache {

    /** Has to get a higher number when the scan finds other things than before, so old files don't count anymore. */
    private static final String HEADER = "1 - Found graphics objects of mods. This file can get deleted at any time.";
    private static final char SEPARATOR = '|';

    @Nullable
    private final Path file;
    private final Map<String, Set<String>> oldEntries = new HashMap<>();
    private final Map<String, Set<String>> entries = new TreeMap<>();

    /**
     * @param file NULL to remember nothing
     */
    GraphicsWrapperCache(@Nullable Path file) {
        this.file = file;
        if ((file == null) || !Files.isRegularFile(file)) return;
        try {
            List<String> lines = Files.readAllLines(file);
            if (lines.isEmpty() || !lines.getFirst().equals(HEADER)) return;
            for (String line : lines.subList(1, lines.size())) {
                int separator = line.lastIndexOf(SEPARATOR);
                if (separator < 0) continue;
                String wrappers = line.substring(separator + 1);
                this.oldEntries.put(line.substring(0, separator), wrappers.isEmpty() ? Set.of() : Set.of(wrappers.split(",")));
            }
        } catch (IOException | RuntimeException ex) {
            this.oldEntries.clear();
        }
    }

    /**
     * Identifies a JAR and its content. Only contains the name and not the whole path, because that can contain the name of the user.
     */
    @NotNull
    static String createKey(@NotNull Path jar) throws IOException {
        return Files.size(jar) + "," + Files.getLastModifiedTime(jar).toMillis() + "," + jar.getFileName();
    }

    /**
     * Returns the internal names of the wrappers in a JAR, or NULL if it has to get scanned.
     */
    @Nullable
    Set<String> get(@NotNull String key) {
        Set<String> wrappers = this.oldEntries.get(key);
        if (wrappers != null) this.entries.put(key, wrappers);
        return wrappers;
    }

    void put(@NotNull String key, @NotNull Collection<String> wrappers) {
        this.entries.put(key, Set.copyOf(wrappers));
    }

    /**
     * Writes the file if something is different. Mods that aren't installed anymore disappear from it.
     */
    void save() {
        if ((this.file == null) || this.entries.equals(this.oldEntries)) return;
        try {
            StringBuilder content = new StringBuilder(HEADER).append('\n');
            this.entries.forEach((key, wrappers) -> content.append(key).append(SEPARATOR).append(String.join(",", wrappers)).append('\n'));
            Files.createDirectories(this.file.getParent());
            Files.writeString(this.file, content);
        } catch (IOException ex) {
            // Nothing is lost, it only gets scanned again the next time
            HudWeaving.logFailure("file for found graphics objects", ex);
        }
    }

}
