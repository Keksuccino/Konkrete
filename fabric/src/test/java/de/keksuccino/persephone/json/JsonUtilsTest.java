package de.keksuccino.persephone.json;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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

}
