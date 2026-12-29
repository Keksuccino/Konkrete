package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.file.HashAlgorithm;
import de.keksuccino.persephone.file.UserPathResolver;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.Placeholder;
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

import static org.junit.jupiter.api.Assertions.*;

class FilePlaceholdersTest {

    @TempDir
    private Path directory;
    private UserPathResolver resolver;

    @BeforeEach
    void createResolver() throws IOException {
        this.resolver = UserPathResolver.forDirectory(this.directory).build();
    }

    private static String await(Placeholder placeholder, DeserializedPlaceholderString dps) {
        return AsyncValues.await(() -> placeholder.getReplacementFor(dps), text -> !text.isEmpty());
    }

    // ---------------------------------------- Text ----------------------------------------

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"null,null,null,1|2||4", "all,', ',2,'1, 2, , 4'", "last,null,null,4", "last,null,2,|4", "last,-,3,2--4", "last,null,99,1|2||4", "last,null,0,4", "last,null,abc,4", "LAST,null,1,4", "other,null,1,1|2||4"})
    void joinsTheLines(String mode, String separator, String lastLines, String expected) throws IOException {
        Files.writeString(this.directory.resolve("a.txt"), "1\r\n2\n\n4\n");
        DeserializedPlaceholderString dps = DeserializedPlaceholderString.of("file_text", "path_or_url", "/a.txt");
        if (mode != null) dps.params.put("mode", mode);
        if (separator != null) dps.params.put("separator", separator);
        if (lastLines != null) dps.params.put("last_lines", lastLines);
        FileTextPlaceholder placeholder = new FileTextPlaceholder(this.resolver::resolve);
        assertEquals("", placeholder.getReplacementFor(dps));
        assertEquals(expected.replace("|", "\n"), await(placeholder, dps));
    }

    @Test
    void onlyWrittenLineBreaksGetConvertedInTheSeparator() throws IOException {
        Files.writeString(this.directory.resolve("a.txt"), "1\n2");
        FileTextPlaceholder placeholder = new FileTextPlaceholder(this.resolver::resolve);
        assertEquals("1\n\\t2", await(placeholder, DeserializedPlaceholderString.of("file_text", "path_or_url", "a.txt", "separator", "\\n\\t")));
        // The same file again with another separator
        assertEquals("1+2", await(placeholder, DeserializedPlaceholderString.of("file_text", "path_or_url", "a.txt", "separator", "+")));
        assertEquals("", placeholder.getReplacementFor(DeserializedPlaceholderString.of("file_text")));
    }

    @Test
    void readsLinks() throws IOException {
        try (WebTestServer server = new WebTestServer()) {
            server.onText("/a.txt", "1\n2");
            FileTextPlaceholder placeholder = new FileTextPlaceholder(this.resolver::resolve);
            assertEquals("2", await(placeholder, DeserializedPlaceholderString.of("file_text", "path_or_url", server.url("/a.txt"), "mode", "last")));
        }
    }

    // ---------------------------------------- Info ----------------------------------------

    @Test
    void sizeAndHash() throws IOException {
        Files.writeString(this.directory.resolve("a.txt"), "hello");
        FileInfoPlaceholder size = new FileInfoPlaceholder("file_size", "0", file -> Long.toString(Files.size(file)), this.resolver::resolve);
        FileInfoPlaceholder hash = new FileInfoPlaceholder("file_md5", "", HashAlgorithm.MD5::hash, this.resolver::resolve);
        try (FreshValuesScope ignored = FreshValuesScope.enter()) {
            assertEquals("5", size.getReplacementFor(DeserializedPlaceholderString.of("file_size", "path", " /a.txt ")));
            assertEquals("5d41402abc4b2a76b9719d911017c592", hash.getReplacementFor(DeserializedPlaceholderString.of("file_md5", "path", "a.txt")));
            for (String path : new String[]{"", "missing.txt", "https://example.com/a.txt", "../a.txt"}) {
                assertEquals("0", size.getReplacementFor(DeserializedPlaceholderString.of("file_size", "path", path)), path);
                assertEquals("", hash.getReplacementFor(DeserializedPlaceholderString.of("file_md5", "path", path)), path);
            }
        }
        assertEquals("0", size.getReplacementFor(DeserializedPlaceholderString.of("file_size")));
    }

}
