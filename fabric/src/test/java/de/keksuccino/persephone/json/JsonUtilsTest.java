package de.keksuccino.persephone.json;

import de.keksuccino.persephone.web.WebTestServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonUtilsTest {

    @TempDir
    Path directory;

    @Test
    void readsValuesOutOfFiles() throws Exception {
        Path file = Files.writeString(this.directory.resolve("file.json"), "\uFEFF{\n  \"name\": \"Grüße\",\r\n  \"list\": [1, 2]\n}\n");
        assertEquals(List.of("Grüße"), JsonUtils.getJsonValueByPath(file.toFile(), "$.name"));
        assertEquals(List.of("2"), JsonUtils.getJsonValueByPath(file.toFile(), "$.list[1]"));
        assertEquals(List.of(), JsonUtils.getJsonValueByPath(this.directory.resolve("missing.json").toFile(), "$.name"));
    }

    @Test
    void returnsEveryMatchAsItsOwnValue() {
        String json = "{\"mods\":[{\"id\":\"a\",\"size\":1},{\"id\":\"\\\"b\\\"\",\"size\":null}],\"tags\":[\"x\",\"y\"]}";
        assertEquals(List.of("a", "\"b\""), JsonUtils.getJsonValueByPath(json, "$.mods[*].id"));
        assertEquals(List.of("x", "y"), JsonUtils.getJsonValueByPath(json, "$.tags[*]"));
        assertEquals(List.of("[\"x\",\"y\"]"), JsonUtils.getJsonValueByPath(json, "$.tags"));
        assertEquals(List.of("12345678.5", "1.0E300", "0.1"), JsonUtils.getJsonValueByPath("[12345678.5,1e300,0.1]", "$[*]"));
        assertEquals(List.of("{\"id\":\"a\",\"size\":1}"), JsonUtils.getJsonValueByPath(json, "$.mods[0]"));
        assertEquals(List.of("null"), JsonUtils.getJsonValueByPath(json, "$.mods[1].size"));
        assertEquals(List.of(), JsonUtils.getJsonValueByPath(json, "$.missing"));
        assertEquals(List.of(), JsonUtils.getJsonValueByPath("no json", "$.missing"));
    }

    @Test
    void readsValuesFromTheWeb() throws Exception {
        try (WebTestServer server = new WebTestServer()) {
            server.onText("/file.json", "{\n  \"name\": \"Grüße\"\n}");
            assertEquals(List.of("Grüße"), JsonUtils.getJsonValueByPath(URI.create(server.url("/file.json")), "$.name"));
            assertEquals(1, server.requests.size());
            assertEquals(List.of(), JsonUtils.getJsonValueByPath(URI.create(server.url("/missing")), "$.name"));
        }
    }

}
