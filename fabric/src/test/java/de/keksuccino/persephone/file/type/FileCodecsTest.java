package de.keksuccino.persephone.file.type;

import de.keksuccino.persephone.file.FileUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FileCodecsTest {

    @TempDir
    Path directory;

    private final FileCodecs<String> codecs = new FileCodecs<String>(Component.literal("Test")).register(FileTypes.JSON, in -> "json:" + FileUtils.readText(in)).register(FileTypes.PNG, in -> "png");

    @Test
    void usesTheCodecThatFitsToTheFile() throws Exception {
        assertEquals("json:{}", this.codecs.read(Files.writeString(this.directory.resolve("data.json"), "{}")));
        assertEquals("png", this.codecs.read(Files.write(this.directory.resolve("image.json"), FileTypesTest.png("IDAT"))));
        assertThrows(IOException.class, () -> this.codecs.read(Files.writeString(this.directory.resolve("notes.txt"), "text")));
        this.codecs.fallback(FileTypes.JSON);
        assertEquals("json:text", this.codecs.read(this.directory.resolve("notes.txt")));
    }

    @Test
    void readsResources() throws Exception {
        Identifier location = Identifier.fromNamespaceAndPath("test", "data/file.json");
        ResourceManager resources = createResources(location, "{}");
        assertEquals("json:{}", this.codecs.read(resources, location));
        assertThrows(FileNotFoundException.class, () -> this.codecs.read(resources, Identifier.fromNamespaceAndPath("test", "missing.json")));
    }

    @Test
    void theGroupAlwaysHasAllTypesWithACodec() {
        FileTypeGroup group = this.codecs.getGroup();
        assertEquals(List.of(FileTypes.JSON, FileTypes.PNG), group.getTypes());
        FileCodec<String> newCodec = in -> "new";
        this.codecs.register(FileTypes.GIF, in -> "gif").register(FileTypes.JSON, newCodec);
        assertEquals(List.of(FileTypes.JSON, FileTypes.PNG, FileTypes.GIF), group.getTypes());
        assertSame(newCodec, this.codecs.get(FileTypes.JSON));
        assertNull(this.codecs.get(FileTypes.MP3));
    }

    /**
     * Has only one file. A real resource manager would need resource packs.
     */
    private static ResourceManager createResources(Identifier location, String content) {
        return (ResourceManager) Proxy.newProxyInstance(FileCodecsTest.class.getClassLoader(), new Class<?>[] {ResourceManager.class}, (proxy, method, arguments) -> {
            if (!method.getName().equals("open")) throw new UnsupportedOperationException(method.getName());
            if (!location.equals(arguments[0])) throw new FileNotFoundException(arguments[0].toString());
            InputStream in = new ByteArrayInputStream(content.getBytes());
            return in;
        });
    }

}
