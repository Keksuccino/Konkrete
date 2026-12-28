package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.file.UserPathResolver;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.placeholders.AsyncValues;
import de.keksuccino.persephone.web.WebTestServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Texts of users depend on how the values look, so none of these results can ever change.
 */
class JsonPlaceholderTest {

    private static final String JSON = "{\"id\":\"a\",\"number\":1,\"decimal\":12345678.5,\"null\":null,\"quoted\":\"\\\"x\\\"\",\"quote\":\"\\\"\",\"empty\":\"\",\"object\":{\"x\":1,\"y\":{\"k\":\"v\"}},\"mods\":[{\"id\":\"a\"},{\"id\":\"b\"}]}";

    @TempDir
    private Path directory;
    private JsonPlaceholder placeholder;

    @BeforeEach
    void createPlaceholder() throws IOException {
        UserPathResolver resolver = UserPathResolver.forDirectory(this.directory).build();
        this.placeholder = new JsonPlaceholder(resolver::resolve);
    }

    private String read(String source, String path) {
        // Files get read right away this way
        try (FreshValuesScope ignored = FreshValuesScope.enter()) {
            return this.placeholder.getReplacementFor(DeserializedPlaceholderString.of("json", "source", source, "json_path", path));
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"$.id|a", "$.number|1", "$.decimal|1.23456785E7", "$.quoted|x", "$.empty|''", "$.object|{x=1, y={k=v}}", "$.mods|'[{\"id\":\"a\"},{\"id\":\"b\"}]'", "$.mods[*].id|'[\"a\",\"b\"]'", "$..k|'[\"v\"]'", "$.mods[?(@.id=='c')]|[]", "$.mods[-1].id|b", "$.mods.length()|2"})
    void valuesLookTheSameAsAlways(String path, String expected) {
        assertEquals(expected, this.read(JSON, path));
        assertEquals(expected, this.read(JSON, path));
    }

    @Test
    void errorsAreAFixedText() {
        for (String path : new String[]{"$.missing", "$.null", "$.quote", "$.mods[5]", "$[", ""}) assertEquals(JsonDocument.ERROR_TEXT, this.read(JSON, path), path);
        assertEquals(JsonDocument.ERROR_TEXT, this.read("{not json}}", "$.a"));
        assertNull(this.placeholder.getReplacementFor(DeserializedPlaceholderString.of("json", "source", JSON)));
        assertNull(this.placeholder.getReplacementFor(DeserializedPlaceholderString.of("json", "json_path", "$")));
    }

    @Test
    void readsFiles() throws IOException {
        Path file = Files.writeString(Files.createDirectories(this.directory.resolve("config")).resolve("a.json"), "{\n  \"a\": \"one\n\"\n}");
        assertEquals("one", this.read("/config/a.json", "$.a"));
        assertEquals("one", this.read(file.toString(), "$.a"));
        Files.writeString(file, "{\"a\":\"two\"}");
        assertEquals("two", this.read("config/a.json", "$.a"));
        assertEquals(JsonDocument.ERROR_TEXT, this.read("config/a.json", "$.b"));
    }

    @Test
    void missingAndForbiddenFilesKeepThePlaceholder() throws IOException {
        Path outside = Files.writeString(this.directory.resolveSibling(this.directory.getFileName() + "-outside.json"), "{\"a\":1}");
        try {
            for (String source : new String[]{"missing.json", "../" + outside.getFileName(), outside.toString(), "//server/a.json", "C:/a.json", "text"}) assertNull(this.read(source, "$.a"), source);
        } finally {
            Files.delete(outside);
        }
    }

    @Test
    void outsideOfScriptsFilesLoadInTheBackground() throws IOException {
        Files.writeString(this.directory.resolve("a.json"), "{\"a\":\"one\"}");
        DeserializedPlaceholderString dps = DeserializedPlaceholderString.of("json", "source", "a.json", "json_path", "$.a");
        assertEquals("", this.placeholder.getReplacementFor(dps));
        assertEquals("one", AsyncValues.await(() -> this.placeholder.getReplacementFor(dps), text -> !text.isEmpty()));
    }

    @Test
    void loadsFromTheWebOnlyOnce() throws IOException {
        try (WebTestServer server = new WebTestServer()) {
            server.onText("/a.json", "{\"a\":\"one\",\"b\":2}");
            server.on("/missing.json", exchange -> WebTestServer.respond(exchange, 404, ""));
            String url = server.url("/a.json");
            assertEquals("", this.read(url, "$.a"));
            assertEquals("one", AsyncValues.await(() -> this.read(url, "$.a"), text -> !text.isEmpty()));
            assertEquals("2", this.read(url, "$.b"));
            assertEquals(1, server.requests.size());
            // Keeps the placeholder as soon as it is clear that it doesn't work
            AsyncValues.await(() -> this.read(server.url("/missing.json"), "$.a"), Objects::isNull);
        }
    }

}
