package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.HashAlgorithm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChecksumTest {

    private static final String SHA_256 = "ab".repeat(32);
    private static final String OTHER = "cd".repeat(32);

    @Test
    void recognizesTheAlgorithm() {
        assertEquals(HashAlgorithm.MD5, Checksum.of("AB".repeat(16)).algorithm());
        assertEquals(HashAlgorithm.SHA_1, Checksum.of("ab".repeat(20)).algorithm());
        assertEquals(new Checksum(HashAlgorithm.SHA_256, SHA_256), Checksum.of(" " + SHA_256.toUpperCase() + "\n"));
        assertEquals(HashAlgorithm.SHA_512, Checksum.of("ab".repeat(64)).algorithm());
        assertThrows(IllegalArgumentException.class, () -> Checksum.of("zz".repeat(32)));
        assertThrows(IllegalArgumentException.class, () -> Checksum.of("abcd"));
        assertThrows(IllegalArgumentException.class, () -> new Checksum(HashAlgorithm.MD5, SHA_256));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "%s",
            "%s\n",
            "%s  another name.zip",
            "sha256:%s",
            "# Comment\r\n" + "cdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcd  other.zip\r\n%s *./build/file.zip",
            "SHA256 (other.zip) = cdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcd\nSHA256 (file.zip) = %s"
    })
    void readsChecksumFiles(String content) throws IOException {
        assertEquals(SHA_256, Checksum.parse(content.formatted(SHA_256), "file.zip").hash());
    }

    @Test
    void failsIfTheFileIsNotInTheList() {
        assertThrows(IOException.class, () -> Checksum.parse(SHA_256 + "  a.zip\n" + OTHER + "  b.zip", "file.zip"));
        assertThrows(IOException.class, () -> Checksum.parse("<html>Not found</html>", "file.zip"));
        assertThrows(IOException.class, () -> Checksum.parse("", "file.zip"));
    }

}
