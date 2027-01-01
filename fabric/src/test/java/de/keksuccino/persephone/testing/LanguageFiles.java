package de.keksuccino.persephone.testing;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The language files of Persephone.
 */
public final class LanguageFiles {

    public static final String ENGLISH = "en_us";

    private LanguageFiles() {
    }

    /**
     * @return The texts of all languages, by the name of the file without its ending.
     */
    @NotNull
    public static Map<String, Map<String, String>> readAll() {
        Map<String, Map<String, String>> languages = new TreeMap<>();
        try {
            Path directory = Path.of(Objects.requireNonNull(LanguageFiles.class.getResource("/assets/persephone/lang/" + ENGLISH + ".json")).toURI()).getParent();
            try (Stream<Path> files = Files.list(directory)) {
                for (Path file : files.filter(file -> file.toString().endsWith(".json")).toList()) languages.put(file.getFileName().toString().replace(".json", ""), read(file));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } catch (URISyntaxException ex) {
            throw new IllegalStateException(ex);
        }
        return languages;
    }

    @NotNull
    private static Map<String, String> read(@NotNull Path file) throws IOException {
        Map<String, String> texts = new TreeMap<>();
        try (Reader reader = Files.newBufferedReader(file)) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            for (String key : json.keySet()) texts.put(key, json.get(key).getAsString());
        }
        return texts;
    }

}
