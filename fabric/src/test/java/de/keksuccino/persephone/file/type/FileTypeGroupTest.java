package de.keksuccino.persephone.file.type;

import com.sun.net.httpserver.HttpServer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class FileTypeGroupTest {

    @TempDir
    Path directory;

    @Test
    void contentCountsMoreThanTheName() throws Exception {
        byte[] png = FileTypesTest.png("IHDR", "IDAT");
        byte[] apng = FileTypesTest.png("IHDR", "acTL", "IDAT");
        byte[] zip = {'P', 'K', 3, 4};
        assertSame(FileTypes.PNG, this.detect("image.png", png));
        assertSame(FileTypes.PNG, this.detect("image.jpg", png));
        assertSame(FileTypes.PNG, this.detect("image", png));
        assertSame(FileTypes.APNG, this.detect("image.png", apng));
        assertSame(FileTypes.PNG, this.detect("image.apng", png));
        assertSame(FileTypes.ZIP, this.detect("archive.unknown", zip));
        assertSame(FileTypes.JAR, this.detect("mod.jar", zip));
        assertSame(FileTypes.JSON, this.detect("data.JSON", "{}".getBytes()));
        assertSame(FileTypes.MP3, this.detect("track.mp3", new byte[100]));
        assertNull(this.detect("README", "text".getBytes()));
        assertThrows(NoSuchFileException.class, () -> FileTypeGroup.ALL.detect(this.directory.resolve("missing.png")));
    }

    @Test
    void groupsOnlyFindTheirOwnTypes() {
        FileTypeGroup group = FileTypeGroup.of(Component.literal("Test"), FileTypes.JPEG, FileTypes.PNG);
        assertEquals(List.of("jpg", "jpeg", "jfif", "png"), group.getExtensions());
        assertSame(FileTypes.PNG, group.findByName(Path.of("folder.gif/image.PNG")));
        assertNull(group.findByName("animation.gif"));
        assertNull(group.findByName(".png"));
        assertNull(group.findByContent("GIF89a".getBytes()));
        assertTrue(FileTypeGroup.AUDIO.getTypes().stream().allMatch(type -> type.getKind() == MediaKind.AUDIO));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "https://example.com/image.PNG, persephone:png", "https://example.com/image.png?size=2#top, persephone:png", "https://example.com/download?file=image.gif, persephone:gif",
            "https://example.com/image.png/, null", "https://example.md, null", "https://example.md/, null", "https://example.com/watch, null", "example.com/image.png, null", "ftp://example.com/image.png, null"
    })
    void looksOnlyAtTheRelevantPartsOfUrls(String url, String expected) {
        FileType type = FileTypeGroup.ALL.findByUrl(url);
        assertEquals(expected, (type != null) ? type.toString() : null);
    }

    @Test
    void typesCanRecognizeSpecialUrls() {
        FileType platform = FileType.builder(Identifier.fromNamespaceAndPath("test", "platform"), MediaKind.VIDEO).urls(url -> url.getPath().startsWith("/watch")).build();
        FileTypeGroup group = FileTypeGroup.of(Component.empty(), FileTypes.MP4, platform);
        assertSame(platform, group.findByUrl("https://example.com/watch?v=1"));
        assertSame(FileTypes.MP4, group.findByUrl("https://example.com/watch/video.mp4"));
        assertNull(group.findByName("watch"));
    }

    @Test
    void asksTheServerOnlyIfTheUrlDoesNotTellTheType() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            String[] answer = exchange.getRequestURI().getPath().substring(1).split(",");
            exchange.getResponseHeaders().add("Content-Type", answer[0].replace('_', '/'));
            if (answer.length > 1) exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"" + answer[1].replace('_', '.') + "\"");
            exchange.sendResponseHeaders(answer[0].equals("missing") ? 404 : 200, -1L);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            assertSame(FileTypes.PNG, FileTypeGroup.ALL.detectWeb(url + "missing/image.png"));
            assertEquals(0, requests.get());
            assertSame(FileTypes.WEBP, FileTypeGroup.ALL.detectWeb(url + "image_webp"));
            assertSame(FileTypes.WEBP, FileTypeGroup.ALL.detectWeb(url + "image_webp,photo_jpg"));
            assertSame(FileTypes.JSON, FileTypeGroup.ALL.detectWeb(url + "text_plain,data_json"));
            assertSame(FileTypes.PLAIN_TEXT, FileTypeGroup.ALL.detectWeb(url + "text_plain"));
            assertSame(FileTypes.OGG, FileTypeGroup.ALL.detectWeb(url + "application_octet-stream,sound_ogg"));
            assertNull(FileTypeGroup.ALL.detectWeb(url + "application_octet-stream"));
            assertThrows(IOException.class, () -> FileTypeGroup.ALL.detectWeb(url + "missing"));
        } finally {
            server.stop(0);
        }
    }

    private FileType detect(String name, byte[] content) throws IOException {
        return FileTypeGroup.ALL.detect(Files.write(this.directory.resolve(name), content));
    }

}
