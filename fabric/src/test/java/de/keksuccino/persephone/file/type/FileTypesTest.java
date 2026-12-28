package de.keksuccino.persephone.file.type;

import de.keksuccino.persephone.web.ContentType;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FileTypesTest {

    private static final byte[] PNG_START = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    @Test
    void everyTypeOnlyRecognizesItsOwnContent() {
        Map<FileType, byte[]> samples = new LinkedHashMap<>();
        samples.put(FileTypes.PNG, png("IHDR", "gAMA", "IDAT", "acTL"));
        samples.put(FileTypes.APNG, png("IHDR", "gAMA", "acTL", "IDAT"));
        samples.put(FileTypes.JPEG, bytes(0xFF, 0xD8, 0xFF, 0xE0));
        samples.put(FileTypes.GIF, text("GIF89a"));
        samples.put(FileTypes.WEBP, text("RIFF\1\2\3\4WEBPVP8 "));
        samples.put(FileTypes.BMP, text("BM\1\2\3\4\0\0\0\0"));
        samples.put(FileTypes.ICO, bytes(0, 0, 1, 0, 1, 0));
        samples.put(FileTypes.ICNS, text("icns\0\0\1\2"));
        samples.put(FileTypes.OGG, text("OggS" + "\0".repeat(24) + "\1vorbis"));
        samples.put(FileTypes.OPUS, text("OggS" + "\0".repeat(24) + "OpusHead"));
        samples.put(FileTypes.OGV, text("OggS" + "\0".repeat(25) + "theora"));
        samples.put(FileTypes.WAV, text("RIFF\1\2\3\4WAVEfmt "));
        samples.put(FileTypes.MP3, bytes(0xFF, 0xFB, 0x90, 0x00));
        samples.put(FileTypes.FLAC, text("fLaC"));
        samples.put(FileTypes.M4A, text("\0\0\0\40ftypM4A "));
        samples.put(FileTypes.MP4, text("\0\0\0\40ftypisom"));
        samples.put(FileTypes.MOV, text("\0\0\0\40ftypqt  "));
        samples.put(FileTypes.AVI, text("RIFF\1\2\3\4AVI LIST"));
        samples.put(FileTypes.WEBM, matroska("webm"));
        samples.put(FileTypes.MKV, matroska("matroska"));
        samples.put(FileTypes.TTF, bytes(0, 1, 0, 0, 0, 12));
        samples.put(FileTypes.OTF, text("OTTO"));
        samples.forEach((type, sample) -> {
            List<FileType> matches = FileTypeRegistry.getAll().stream().filter(other -> other.matchesContent(sample)).toList();
            assertEquals(List.of(type), matches);
        });
        assertEquals(List.of(FileTypes.ZIP, FileTypes.JAR), FileTypeRegistry.getAll().stream().filter(type -> type.matchesContent(bytes('P', 'K', 3, 4))).toList());
        assertTrue(FileTypeRegistry.getAll().stream().filter(FileType::hasSignature).allMatch(type -> samples.containsKey(type) || type.matchesContent(bytes('P', 'K', 3, 4))));
    }

    @Test
    void harmlessContentIsUnknown() {
        for (byte[] content : new byte[][] {{}, text("B"), text("BMW is a car brand"), bytes(0xFF, 0xFE, 'a', 0), text("RIFF"), text("\0\0\0\40ftypavif"), bytes(0x1A, 0x45, 0xDF, 0xA3)}) {
            assertNull(FileTypeGroup.ALL.findByContent(content));
        }
        // Broken chunk length, and a file that ends in the middle of the header
        assertSame(FileTypes.PNG, FileTypeGroup.ALL.findByContent(join(PNG_START, bytes(0xFF, 0xFF, 0xFF, 0xFF, 'I', 'H', 'D', 'R', 0, 0))));
        assertSame(FileTypes.PNG, FileTypeGroup.ALL.findByContent(join(PNG_START, bytes(0, 0, 0))));
    }

    @Test
    void namesAndMimeTypesAreUniqueAndFitToTheWebPackage() {
        Set<String> extensions = new HashSet<>();
        for (FileType type : FileTypes.getAll()) {
            for (String extension : type.getExtensions()) {
                assertTrue(extensions.add(extension), extension);
                ContentType contentType = ContentType.ofExtension(extension);
                if (contentType != ContentType.UNKNOWN) assertTrue(type.matchesMimeType(contentType.toString()), extension);
            }
        }
        assertSame(FileTypes.PLAIN_TEXT, FileTypeGroup.ALL.findByMimeType("Text/Plain; charset=utf-8"));
    }

    @Test
    void modsCanAddTypesButNotReplaceExistingOnes() {
        Identifier id = Identifier.fromNamespaceAndPath("test", "model");
        assertNull(FileTypeRegistry.get(id));
        FileType type = FileTypeRegistry.register(FileType.builder(id, MediaKind.IMAGE).extensions(".TestModel", "png").mimeTypes("Application/X-Model").build());
        assertSame(type, FileTypeRegistry.get(id));
        assertTrue(FileTypeGroup.IMAGES.contains(type));
        assertSame(type, FileTypeGroup.ALL.findByName("folder/file.testmodel"));
        assertSame(type, FileTypeGroup.ALL.findByMimeType("application/x-model"));
        assertSame(FileTypes.PNG, FileTypeGroup.ALL.findByName("image.png"));
        assertThrows(IllegalArgumentException.class, () -> FileTypeRegistry.register(FileType.builder(id, MediaKind.OTHER).build()));
        assertThrows(IllegalArgumentException.class, () -> FileType.builder(id, MediaKind.OTHER).extensions("."));
    }

    static byte[] png(String... chunks) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(PNG_START);
        for (String chunk : chunks) {
            out.writeBytes(ByteBuffer.allocate(4).putInt(5).array());
            out.writeBytes(text(chunk));
            out.writeBytes(new byte[5 + 4]);
        }
        return out.toByteArray();
    }

    private static byte[] matroska(String type) {
        return join(bytes(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42, 0x86, 0x81, 0x01, 0x42, 0x82, 0x80 | type.length()), text(type));
    }

    private static byte[] join(byte[] first, byte[] second) {
        return ByteBuffer.allocate(first.length + second.length).put(first).put(second).array();
    }

    private static byte[] text(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static byte[] bytes(int... values) {
        byte[] bytes = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            bytes[i] = (byte) values[i];
        }
        return bytes;
    }

}
