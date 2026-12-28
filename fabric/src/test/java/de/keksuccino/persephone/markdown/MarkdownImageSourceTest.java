package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.file.PathProtection;
import de.keksuccino.persephone.file.UserPathResolver;
import de.keksuccino.persephone.markdown.MarkdownImageSource.Type;
import de.keksuccino.persephone.rendering.texture.ImageTexture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MarkdownImageSourceTest {

    @TempDir
    private Path directory;
    private UserPathResolver resolver;

    @BeforeEach
    void createImages() throws IOException {
        Path game = this.directory.resolve("game");
        Path minecraft = this.directory.resolve("minecraft");
        createImage(game.resolve("config/my mod/cat (1).png"), 3);
        createImage(game.resolve("bin/cat.png"), 4);
        createImage(minecraft.resolve("screenshots/cat.png"), 5);
        createImage(this.directory.resolve("secret.png"), 6);
        this.resolver = UserPathResolver.forDirectory(game).addDirectory(".minecraft", minecraft).protection(PathProtection.MINECRAFT).build();
    }

    private static void createImage(Path file, int width) throws IOException {
        Files.createDirectories(file.getParent());
        ImageIO.write(new BufferedImage(width, 2, BufferedImage.TYPE_INT_ARGB), "png", file.toFile());
    }

    private ImageTexture load(String source) {
        ImageTexture.Builder builder = MarkdownImageSource.parse(source).createTexture(this.resolver::resolve);
        assertNotNull(builder);
        return builder.load();
    }

    @ParameterizedTest
    @CsvSource({
            "config/mymod/cat.png, FILE, config/mymod/cat.png",
            "/config/mymod/cat.png, FILE, /config/mymod/cat.png",
            ".minecraft/cat.png, FILE, .minecraft/cat.png",
            "cat.png, FILE, cat.png",
            "C:/Games/cat.png, FILE, C:/Games/cat.png",
            "https://example.com/cat.png, WEB, https://example.com/cat.png",
            "HTTP://localhost:8080/cat.png, WEB, HTTP://localhost:8080/cat.png",
            "mymod:textures/cat.png, RESOURCE, mymod:textures/cat.png"
    })
    void recognizesTheTypeOfEverySource(String source, Type type, String location) {
        assertEquals(new MarkdownImageSource(type, location), MarkdownImageSource.parse(" " + source + " "));
    }

    @ParameterizedTest
    @CsvSource({"config/my mod/cat (1).png, 3", "/config/my mod/cat (1).png, 3", "config\\my mod\\cat (1).png, 3", ".minecraft/screenshots/cat.png, 5"})
    void loadsFiles(String source, int width) throws Exception {
        try (ImageTexture texture = this.load(source)) {
            texture.whenLoaded().get(10L, TimeUnit.SECONDS);
            assertEquals(width, texture.getWidth());
        }
    }

    @Test
    void loadsFilesByTheirCompletePath() throws Exception {
        try (ImageTexture texture = this.load(this.directory.resolve("game/config/my mod/cat (1).png").toString())) {
            texture.whenLoaded().get(10L, TimeUnit.SECONDS);
            assertEquals(3, texture.getWidth());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"../secret.png", "bin/cat.png", "missing.png"})
    void neverLoadsFilesOutsideOfTheAllowedDirectories(String source) {
        try (ImageTexture texture = this.load(source)) {
            assertThrows(ExecutionException.class, () -> texture.whenLoaded().get(10L, TimeUnit.SECONDS));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "mymod:", "mymod:textures/../../a.png", "file:///etc/hosts", "ftp://example.com/a.png"})
    void emptyAndImpossibleSourcesHaveNoImage(String source) {
        assertNull(MarkdownImageSource.parse(source).createTexture(this.resolver::resolve));
    }

}
