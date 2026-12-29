package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.rendering.font.color.ColorGlyph;
import de.keksuccino.persephone.rendering.font.color.ColorPainter;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Keeps the colored glyphs of a font that got drawn lately. Zooming draws the same emojis at a new size in nearly every frame, and reading them from the font takes about as long as drawing them.
 */
final class ColorGlyphCache {

    /** How long everything stays after the last time something got used. */
    static final long KEPT_NANOS = TimeUnit.SECONDS.toNanos(1L);
    /** Enough for a few hundred typical emojis. */
    static final int MAX_SHAPE_BYTES = 8 * 1024 * 1024;

    private static final Logger LOGGER = LogManager.getLogger();
    private static final int MAX_IMAGES = 64;

    private final ColorGlyphReader reader;
    private final Int2ObjectLinkedOpenHashMap<BufferedImage> images = new Int2ObjectLinkedOpenHashMap<>();
    /** Also remembers glyphs without shapes, because looking for them again would take as long as the first time. */
    private final Int2ObjectLinkedOpenHashMap<Optional<ColorGlyph>> shapes = new Int2ObjectLinkedOpenHashMap<>();
    private int shapeBytes;
    @Nullable
    private ColorPainter painter;
    private boolean used;
    private long lastUsedNanos;

    ColorGlyphCache(@NotNull ColorGlyphReader reader) {
        this.reader = reader;
    }

    @NotNull
    ColorGlyphReader reader() {
        return this.reader;
    }

    /**
     * Returns the shapes of a glyph, or NULL if it doesn't consist of shapes.
     */
    @Nullable
    ColorGlyph findShapes(int glyph) {
        this.used = true;
        Optional<ColorGlyph> shapes = this.shapes.getAndMoveToFirst(glyph);
        if (shapes == null) {
            shapes = Optional.ofNullable(this.reader.findShapes(glyph));
            this.shapes.putAndMoveToFirst(glyph, shapes);
            this.shapeBytes += getMemorySize(shapes);
            while ((this.shapeBytes > MAX_SHAPE_BYTES) && (this.shapes.size() > 1)) this.shapeBytes -= getMemorySize(this.shapes.removeLast());
        }
        return shapes.orElse(null);
    }

    private static int getMemorySize(@NotNull Optional<ColorGlyph> shapes) {
        return shapes.map(ColorGlyph::memorySize).orElse(0);
    }

    /**
     * Returns the decoded image of a glyph.
     *
     * @return NULL if the image is broken
     */
    @Nullable
    BufferedImage decodeImage(int glyph, @NotNull ColorGlyphReader.EmbeddedBitmap bitmap) {
        this.used = true;
        // Fonts can have the same glyph in multiple sizes
        int key = (bitmap.ppem() << 16) | glyph;
        BufferedImage image = this.images.getAndMoveToFirst(key);
        if (image != null) return image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(bitmap.imageData()));
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to read the image of a colored character!", ex);
        }
        if (image == null) return null;
        if (this.images.size() >= MAX_IMAGES) this.images.removeLast();
        this.images.putAndMoveToFirst(key, image);
        return image;
    }

    @NotNull
    ColorPainter painter() {
        if (this.painter == null) this.painter = new ColorPainter();
        return this.painter;
    }

    /**
     * Frees everything if nothing got used for a moment. All fonts that share the file call this right after each other with the same time. The first call already resets if something got used, so the
     * others only free something if the last use is long enough ago.
     */
    void cleanUp(long nowNanos) {
        if (this.used) {
            this.used = false;
            this.lastUsedNanos = nowNanos;
        } else if ((nowNanos - this.lastUsedNanos) > KEPT_NANOS) {
            this.images.clear();
            this.shapes.clear();
            this.shapeBytes = 0;
            this.painter = null;
        }
    }

    /**
     * How many glyphs are in memory right now.
     */
    int size() {
        return this.images.size() + this.shapes.size();
    }

}
