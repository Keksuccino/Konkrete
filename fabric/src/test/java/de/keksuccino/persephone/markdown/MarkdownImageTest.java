package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.style.MarkdownImageScaling;
import de.keksuccino.persephone.rendering.texture.ImageTexture;
import de.keksuccino.persephone.rendering.texture.RenderableTexture;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class MarkdownImageTest {

    private final Texture texture = new Texture();

    private static final class Texture implements RenderableTexture {

        private int width = 0;
        private int height = 0;

        @Override
        public Identifier getTextureLocation() {
            return null;
        }

        @Override
        public int getWidth() {
            return this.width;
        }

        @Override
        public int getHeight() {
            return this.height;
        }

        private void load(int width, int height) {
            this.width = width;
            this.height = height;
        }

    }

    private MarkdownRenderer render(String text, float width) {
        MarkdownRenderer renderer = new MarkdownTestFont().renderer(text, width).setImageLoader(source -> source.equals("a.png") ? this.texture : null);
        renderer.refresh(true);
        return renderer;
    }

    // ---------------------------------------- Layout ----------------------------------------

    @Test
    void imageGetsItsSpaceWhenItFinishedLoading() {
        MarkdownRenderer renderer = this.render("![](a.png)\n![](missing.png)\ntext", 104);
        assertEquals(List.of(10.0F, 10.0F, 9.0F), renderer.lines.stream().map(line -> line.lineHeight).toList());
        // One of both values can arrive earlier
        this.texture.load(200, 0);
        renderer.refresh(true);
        assertEquals(10.0F, renderer.lines.getFirst().lineHeight);
        this.texture.load(200, 100);
        renderer.refresh(true);
        assertEquals(100.0F, renderer.lines.getFirst().lineWidth);
        assertEquals(50.0F, renderer.lines.getFirst().lineHeight);
        assertEquals(2 + 50 + 2 + 10 + 2, renderer.lines.getLast().offsetY);
        this.texture.load(50, 20);
        renderer.refresh(true);
        assertEquals(20.0F, renderer.lines.getFirst().lineHeight);
    }

    @Test
    void imageCanBeAsWideAsTheWidestLine() {
        this.texture.load(500, 500);
        MarkdownRenderer renderer = this.render("![](a.png)\nwidewidewidewidewide", 54);
        assertEquals(120.0F, renderer.lines.getFirst().lineWidth);
        assertEquals(124.0F, renderer.getWidth());
    }

    @ParameterizedTest
    @CsvSource({"30, 90", "31, 93", "51, 51", "200, 100"})
    void smallImagesCanGrowByWholeFactors(int imageWidth, float expected) {
        this.texture.load(imageWidth, 10);
        MarkdownRenderer renderer = this.render("![](a.png)", 104);
        renderer.getStyle().imageScaling.set(MarkdownImageScaling.WHOLE_MULTIPLE);
        renderer.getStyle().imageMaxScale.set(3.0F);
        renderer.refresh(true);
        assertEquals(expected, renderer.lines.getFirst().lineWidth);
    }

    @Test
    void captionAndFrameNeedSpace() {
        this.texture.load(50, 20);
        MarkdownRenderer renderer = this.render("![two words](a.png)", 44);
        renderer.getStyle().imageCaption.set(true);
        renderer.getStyle().imageCaptionGap.set(3.0F);
        renderer.getStyle().imageFrameWidth.set(1.0F);
        renderer.refresh(true);
        MarkdownImage image = renderer.images.getFirst();
        assertEquals(36.0F, image.width);
        assertEquals(2, image.caption.lines().length);
        assertEquals(40.0F, renderer.lines.getFirst().lineWidth);
        assertEquals(14 + 4 + 3 + 9 + 2 + 9, renderer.lines.getFirst().lineHeight);
    }

    @Test
    void rowsOfTablesAreAsTallAsTheirImages() {
        MarkdownRenderer renderer = this.render("| ![](a.png) | b |\n|---|---|\n| c | d |", 104);
        MarkdownTableContext table = renderer.fragments.getFirst().table;
        assertEquals(9 + 16, table.rows.getFirst().height);
        this.texture.load(40, 30);
        renderer.refresh(true);
        assertEquals(40 + 16, table.columnWidths[0]);
        assertEquals(30 + 16, table.rows.getFirst().height);
        assertEquals(30 + 16, table.rows.getLast().offsetY);
        assertEquals((30 + 16) + (9 + 16) + 3, renderer.lines.getFirst().lineHeight);
    }

    // ---------------------------------------- Cache ----------------------------------------

    private final List<String> loaded = new ArrayList<>();
    private final MarkdownImageCache cache = new MarkdownImageCache(source -> {
        this.loaded.add(source);
        if (source.equals("broken")) throw new IllegalArgumentException("Expected");
        if (source.equals("missing")) return null;
        // Never finishes until the texture gets closed, which interrupts it
        return ImageTexture.ofSource(source, () -> {
            new CountDownLatch(1).await();
            throw new AssertionError();
        });
    });

    @Test
    void imagesStayLoadedWhileSomeoneShowsThem() {
        RenderableTexture first = this.cache.getImage("first");
        ImageTexture second = (ImageTexture) this.cache.getImage("second");
        for (int i = 0; i < MarkdownImageCache.KEPT_TICKS; i++) {
            this.cache.tick();
            assertSame(first, this.cache.getImage("first"));
        }
        assertEquals(ImageTexture.State.CLOSED, second.getState());
        assertEquals(List.of("first", "second"), this.loaded);
        assertNotSame(second, this.cache.getImage("second"));
        // Resource packs can have other images after a reload
        this.cache.clear();
        assertEquals(ImageTexture.State.CLOSED, ((ImageTexture) first).getState());
        assertNotSame(first, this.cache.getImage("first"));
        this.cache.clear();
    }

    @Test
    void textsCanNotStartThousandsOfDownloads() {
        for (int i = 0; i < 1000; i++) this.cache.getImage("image " + i);
        assertEquals(MarkdownImageCache.MAX_LOADING, this.loaded.size());
        ((ImageTexture) this.cache.getImage("image 0")).close();
        for (int i = 0; i < 1000; i++) this.cache.getImage("image " + i);
        assertEquals(MarkdownImageCache.MAX_LOADING + 1, this.loaded.size());
        this.cache.clear();
    }

    @Test
    void impossibleImagesOnlyGetTriedOnce() {
        for (int i = 0; i < 3; i++) {
            assertNull(this.cache.getImage("missing"));
            assertNull(this.cache.getImage("broken"));
        }
        assertEquals(List.of("missing", "broken"), this.loaded);
        this.cache.clear();
    }

}
