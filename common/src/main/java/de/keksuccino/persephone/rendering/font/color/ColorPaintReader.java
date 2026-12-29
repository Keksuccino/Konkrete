package de.keksuccino.persephone.rendering.font.color;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Reads glyphs that consist of colored shapes, from the tables {@code COLR} (<a href="https://learn.microsoft.com/typography/opentype/spec/colr">specification</a>) and {@code CPAL}.<br><br>
 *
 * In version 0, a glyph is a list of shapes with one color each, and every shape is the outline of another glyph. In version 1, it's a tree of small tables, the "paints": some of them are a color or a gradient, and others clip, move,
 * stack or blend the paints below them. Variable fonts have a second kind of most paints, which can change with the font. Those always have their default look here, like the outlines.
 */
@ApiStatus.Internal
public final class ColorPaintReader {

    /**
     * Limits against broken fonts, which can lead to the same paint in many ways, and freeze the game with a few kilobytes. The most detailed emojis have around 7,000 paints, a depth of 10, 6 images at the same time, and 2 MB.
     */
    private static final int MAX_DEPTH = 64;
    private static final int MAX_MEMORY_SIZE = 8 * 1024 * 1024;
    private static final int MAX_IMAGES = 256;
    private static final int MAX_NESTED_IMAGES = 12;
    /** About how many bytes a paint needs without its shape and colors, including its area and its place in a list. */
    private static final int PAINT_SIZE = 128;
    /** The same for a color of a gradient, while its table gets calculated. */
    private static final int STOP_SIZE = 16;
    private static final int LAYER_SIZE = 4;
    private static final int BASE_GLYPH_SIZE = 6;
    private static final int CLIP_SIZE = 7;

    private final ByteBuffer data;
    private final int table;
    private final ColorPalette palette;
    private final IntFunction<Shape> outlines;
    /** The glyphs of version 0. */
    private final int simpleGlyphs;
    private final int simpleGlyphCount;
    /** The glyphs of version 1, and the list with the paints that glyphs use as layers. -1 if the font doesn't have them. */
    private final int paintGlyphs;
    private final int layers;
    private final int clips;

    /** The glyphs that contain the current paint, because a glyph must never contain itself. */
    private final IntArrayList openGlyphs = new IntArrayList();
    /** The colors of the gradients of the current glyph, by their place in the font. Many shapes share the same ones. */
    private final Int2ObjectOpenHashMap<ColorLine> colorLines = new Int2ObjectOpenHashMap<>();
    /** How much the current glyph needs so far. */
    private int memorySize;

    /**
     * @param data contains both tables, as big-endian
     * @param colorTable where the {@code COLR} table starts
     * @param paletteTable where the {@code CPAL} table starts
     * @param outlines returns the outline of a glyph in the units of the font, with Y going down like everywhere in AWT
     * @throws IndexOutOfBoundsException if the tables are broken
     */
    public ColorPaintReader(@NotNull ByteBuffer data, int colorTable, int paletteTable, @NotNull IntFunction<Shape> outlines) {
        this.data = data;
        this.table = colorTable;
        this.palette = new ColorPalette(data, paletteTable);
        this.outlines = outlines;
        this.simpleGlyphCount = this.readUnsignedShort(colorTable + 2);
        this.simpleGlyphs = colorTable + data.getInt(colorTable + 4);
        boolean paints = this.readUnsignedShort(colorTable) >= 1;
        this.paintGlyphs = paints ? this.findTable(14) : -1;
        this.layers = paints ? this.findTable(18) : -1;
        this.clips = paints ? this.findTable(22) : -1;
    }

    private int findTable(int offset) {
        int start = this.data.getInt(this.table + offset);
        return (start == 0) ? -1 : (this.table + start);
    }

    /**
     * If the font has any colored glyphs.
     */
    public boolean hasGlyphs() {
        return (this.simpleGlyphCount > 0) || ((this.paintGlyphs >= 0) && (this.data.getInt(this.paintGlyphs) > 0));
    }

    /**
     * If the font has colors for a glyph. {@link #read(int)} can still return NULL, because this doesn't check if the glyph is broken or empty.
     *
     * @param glyph the ID of the glyph in the font, not a character
     */
    public boolean hasGlyph(int glyph) {
        return (this.findPaint(glyph) >= 0) || (this.findSimpleGlyph(glyph) >= 0);
    }

    /**
     * Reads the picture of a glyph.
     *
     * @param glyph the ID of the glyph in the font, not a character
     * @return NULL if the glyph has no colors, is broken, or has nothing to draw
     */
    @Nullable
    public ColorGlyph read(int glyph) {
        try {
            this.memorySize = 0;
            this.openGlyphs.clear();
            this.colorLines.clear();
            ColorPaint paint = (this.findPaint(glyph) >= 0) ? this.readGlyph(glyph, new AffineTransform(), 0) : this.readSimpleGlyph(glyph);
            // Fonts have to limit the size of all glyphs
            if (paint.area().isEmpty() || !paint.area().isFinite() || (countImages(paint, 0) > MAX_IMAGES)) return null;
            return new ColorGlyph(paint, this.memorySize);
        } catch (IndexOutOfBoundsException ex) {
            return null;
        }
    }

    // ---------------------------------------- Version 0 ----------------------------------------

    private int findSimpleGlyph(int glyph) {
        int record = this.findRecord(this.simpleGlyphs, this.simpleGlyphCount, glyph);
        return ((record >= 0) && (this.readUnsignedShort(record + 4) > 0)) ? record : -1;
    }

    @NotNull
    private ColorPaint readSimpleGlyph(int glyph) {
        int record = this.findSimpleGlyph(glyph);
        if (record < 0) return ColorPaint.NOTHING;
        int first = this.table + this.data.getInt(this.table + 8) + (this.readUnsignedShort(record + 2) * LAYER_SIZE);
        List<ColorPaint> shapes = new ArrayList<>();
        for (int i = 0; (i < this.readUnsignedShort(record + 4)) && this.reserve(PAINT_SIZE); i++) {
            int layer = first + (i * LAYER_SIZE);
            addVisible(shapes, this.clip(this.readUnsignedShort(layer), new AffineTransform(), new ColorPaint.Fill(ColorBrush.Solid.create(this.palette.getColor(this.readUnsignedShort(layer + 2), 1.0F)))));
        }
        return stack(shapes);
    }

    // ---------------------------------------- Version 1 ----------------------------------------

    /**
     * Returns -1 if the glyph has no paint.
     */
    private int findPaint(int glyph) {
        if (this.paintGlyphs < 0) return -1;
        int record = this.findRecord(this.paintGlyphs + 4, this.data.getInt(this.paintGlyphs), glyph);
        return (record >= 0) ? (this.paintGlyphs + this.data.getInt(record + 2)) : -1;
    }

    /**
     * Finds the area that limits a glyph, or NULL if it has none.
     */
    @Nullable
    private Area findClip(int glyph) {
        if (this.clips < 0) return null;
        int low = 0;
        int high = this.data.getInt(this.clips + 1) - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int record = this.clips + 5 + (middle * CLIP_SIZE);
            if (glyph < this.readUnsignedShort(record)) {
                high = middle - 1;
            } else if (glyph > this.readUnsignedShort(record + 2)) {
                low = middle + 1;
            } else {
                int box = this.clips + this.readOffset(record + 4);
                return new Area(this.data.getShort(box + 1), this.data.getShort(box + 3), this.data.getShort(box + 5), this.data.getShort(box + 7));
            }
        }
        return null;
    }

    /**
     * Reads the paint of a glyph and limits it to the area of the glyph.
     */
    @NotNull
    private ColorPaint readGlyph(int glyph, @NotNull AffineTransform transform, int depth) {
        int paint = this.findPaint(glyph);
        if ((paint < 0) || this.openGlyphs.contains(glyph)) return ColorPaint.NOTHING;
        this.openGlyphs.push(glyph);
        ColorPaint content = this.readPaint(paint, transform, depth);
        this.openGlyphs.popInt();
        Area box = this.findClip(glyph);
        if ((box == null) || content.area().isEmpty()) return content;
        if (box.isEmpty()) return ColorPaint.NOTHING;
        ColorShape shape = ColorShape.create(new Rectangle2D.Float(box.left(), box.bottom(), box.right() - box.left(), box.top() - box.bottom()), transform);
        // Most fonts only tell the size of their glyphs with it. Cutting something off needs another image, so that only happens if there is something to cut off.
        boolean upright = (transform.getShearX() == 0.0) && (transform.getShearY() == 0.0);
        return (upright && shape.area().contains(content.area())) ? content : this.clip(shape, content);
    }

    /**
     * @param transform moves everything in the paint to its place in the glyph
     */
    @NotNull
    private ColorPaint readPaint(int paint, @NotNull AffineTransform transform, int depth) {
        if ((depth >= MAX_DEPTH) || !this.reserve(PAINT_SIZE)) return ColorPaint.NOTHING;
        int format = this.data.get(paint) & 0xFF;
        return switch (format) {
            case 1 -> this.readLayers(paint, transform, depth);
            case 2, 3 -> new ColorPaint.Fill(ColorBrush.Solid.create(this.palette.getColor(this.readUnsignedShort(paint + 1), this.readFraction(paint + 3))));
            case 4, 5, 6, 7, 8, 9 -> this.readGradient(paint, format, transform);
            case 10 -> this.clip(this.readUnsignedShort(paint + 4), transform, this.readPaint(paint + this.readOffset(paint + 1), transform, depth + 1));
            case 11 -> this.readGlyph(this.readUnsignedShort(paint + 1), transform, depth + 1);
            case 32 -> this.readComposite(paint, transform, depth);
            default -> {
                if ((format < 12) || (format > 31)) yield ColorPaint.NOTHING;
                AffineTransform inner = new AffineTransform(transform);
                this.applyTransform(paint, format, inner);
                yield this.readPaint(paint + this.readOffset(paint + 1), inner, depth + 1);
            }
        };
    }

    @NotNull
    private ColorPaint readLayers(int paint, @NotNull AffineTransform transform, int depth) {
        if (this.layers < 0) return ColorPaint.NOTHING;
        int count = this.data.get(paint + 1) & 0xFF;
        long first = this.data.getInt(paint + 2) & 0xFFFFFFFFL;
        if ((first + count) > (this.data.getInt(this.layers) & 0xFFFFFFFFL)) return ColorPaint.NOTHING;
        List<ColorPaint> paints = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int offset = this.data.getInt(this.layers + 4 + (((int) first + i) * 4));
            addVisible(paints, this.readPaint(this.layers + offset, transform, depth + 1));
        }
        return stack(paints);
    }

    @NotNull
    private ColorPaint readComposite(int paint, @NotNull AffineTransform transform, int depth) {
        BlendMode mode = BlendMode.byNumber(this.data.get(paint + 4) & 0xFF);
        if (mode == null) return ColorPaint.NOTHING;
        ColorPaint source = this.readPaint(paint + this.readOffset(paint + 1), transform, depth + 1);
        ColorPaint backdrop = this.readPaint(paint + this.readOffset(paint + 5), transform, depth + 1);
        Area area = source.area().intersect(backdrop.area());
        if (mode == BlendMode.CLEAR) area = Area.EMPTY;
        if (mode.showsSourceAlone()) area = area.unite(source.area());
        if (mode.showsBackdropAlone()) area = area.unite(backdrop.area());
        return area.isEmpty() ? ColorPaint.NOTHING : new ColorPaint.Composite(source, mode, backdrop, area);
    }

    @NotNull
    private ColorPaint readGradient(int paint, int format, @NotNull AffineTransform transform) {
        // The second kind of every format has positions that can change with the font
        ColorLine line = this.readColorLine(paint + this.readOffset(paint + 1), (format & 1) != 0);
        if (line == null) return ColorPaint.NOTHING;
        short a = this.data.getShort(paint + 4);
        short b = this.data.getShort(paint + 6);
        ColorBrush brush = switch (format) {
            case 4, 5 -> ColorBrush.Linear.create(line, a, b, this.data.getShort(paint + 8), this.data.getShort(paint + 10), this.data.getShort(paint + 12), this.data.getShort(paint + 14), transform);
            case 6, 7 -> ColorBrush.Radial.create(line, a, b, this.readUnsignedShort(paint + 8), this.data.getShort(paint + 10), this.data.getShort(paint + 12), this.readUnsignedShort(paint + 14), transform);
            // 0 means half a rotation here
            default -> ColorBrush.Sweep.create(line, a, b, (this.readFraction(paint + 8) + 1.0) * 0.5, (this.readFraction(paint + 10) + 1.0) * 0.5, transform);
        };
        return (brush == null) ? ColorPaint.NOTHING : new ColorPaint.Fill(brush);
    }

    @Nullable
    private ColorLine readColorLine(int start, boolean variable) {
        int key = (start << 1) | (variable ? 1 : 0);
        ColorLine line = this.colorLines.get(key);
        if (line != null) return line;
        int extend = this.data.get(start) & 0xFF;
        int count = this.readUnsignedShort(start + 1);
        if (!this.reserve(ColorLine.MEMORY_SIZE + (count * STOP_SIZE))) return null;
        int stops = start + 3;
        int stopSize = variable ? 10 : 6;
        // The place of a color, and its number behind that, because colors with the same place have to keep their order
        long[] order = new long[count];
        for (int i = 0; i < count; i++) {
            order[i] = ((long) this.data.getShort(stops + (i * stopSize)) << 32) | i;
        }
        Arrays.sort(order);
        float[] offsets = new float[count];
        int[] colors = new int[count];
        for (int i = 0; i < count; i++) {
            int stop = stops + ((int) order[i] * stopSize);
            offsets[i] = this.readFraction(stop);
            colors[i] = this.palette.getColor(this.readUnsignedShort(stop + 2), this.readFraction(stop + 4));
        }
        ColorLine.Extend[] modes = ColorLine.Extend.values();
        line = ColorLine.create(offsets, colors, (extend < modes.length) ? modes[extend] : ColorLine.Extend.PAD);
        if (line != null) this.colorLines.put(key, line);
        return line;
    }

    /**
     * Adds the transformation of a paint to the ones of the paints around it.
     */
    private void applyTransform(int paint, int format, @NotNull AffineTransform target) {
        switch (format) {
            case 12, 13 -> {
                int matrix = paint + this.readOffset(paint + 4);
                target.concatenate(new AffineTransform(this.readFixed(matrix), this.readFixed(matrix + 4), this.readFixed(matrix + 8), this.readFixed(matrix + 12), this.readFixed(matrix + 16), this.readFixed(matrix + 20)));
            }
            case 14, 15 -> target.translate(this.data.getShort(paint + 4), this.data.getShort(paint + 6));
            case 16, 17, 18, 19 -> this.applyAround((format >= 18) ? (paint + 8) : -1, AffineTransform.getScaleInstance(this.readFraction(paint + 4), this.readFraction(paint + 6)), target);
            case 20, 21, 22, 23 -> this.applyAround((format >= 22) ? (paint + 6) : -1, AffineTransform.getScaleInstance(this.readFraction(paint + 4), this.readFraction(paint + 4)), target);
            case 24, 25, 26, 27 -> this.applyAround((format >= 26) ? (paint + 6) : -1, AffineTransform.getRotateInstance(this.readAngle(paint + 4)), target);
            default -> this.applyAround((format >= 30) ? (paint + 8) : -1, AffineTransform.getShearInstance(-Math.tan(this.readAngle(paint + 4)), Math.tan(this.readAngle(paint + 6))), target);
        }
    }

    /**
     * @param center where the coordinates of the point are that doesn't move, or -1 if it's the origin
     */
    private void applyAround(int center, @NotNull AffineTransform transform, @NotNull AffineTransform target) {
        if (center < 0) {
            target.concatenate(transform);
            return;
        }
        short x = this.data.getShort(center);
        short y = this.data.getShort(center + 2);
        target.translate(x, y);
        target.concatenate(transform);
        target.translate(-x, -y);
    }

    // ---------------------------------------- Helpers ----------------------------------------

    /**
     * Has to be called for everything that needs memory or time, before the work starts.
     *
     * @return false if the glyph needs too much, so everything that is still missing gets left out
     */
    private boolean reserve(int bytes) {
        this.memorySize += bytes;
        return this.memorySize <= MAX_MEMORY_SIZE;
    }

    /**
     * Counts how many images {@link ColorPainter} needs for a paint, in addition to the one it draws to.
     *
     * @param nested how many of them it already needs at the same time
     * @return more than {@link #MAX_IMAGES} if there are too many at the same time
     */
    private static int countImages(@NotNull ColorPaint paint, int nested) {
        if (nested > MAX_NESTED_IMAGES) return MAX_IMAGES + 1;
        int count = 0;
        if (paint instanceof ColorPaint.Layers layers) {
            for (ColorPaint layer : layers.layers()) {
                count += countImages(layer, nested);
            }
        } else if (paint instanceof ColorPaint.Composite composite) {
            count = 2 + countImages(composite.backdrop(), nested + 2) + countImages(composite.source(), nested + 2);
        } else if ((paint instanceof ColorPaint.Clip clip) && !(clip.content() instanceof ColorPaint.Fill)) {
            count = 1 + countImages(clip.content(), nested + 1);
        }
        return count;
    }

    private static void addVisible(@NotNull List<ColorPaint> target, @NotNull ColorPaint paint) {
        if (!paint.area().isEmpty()) target.add(paint);
    }

    @NotNull
    private static ColorPaint stack(@NotNull List<ColorPaint> layers) {
        if (layers.isEmpty()) return ColorPaint.NOTHING;
        if (layers.size() == 1) return layers.getFirst();
        Area area = Area.EMPTY;
        for (ColorPaint layer : layers) {
            area = area.unite(layer.area());
        }
        return new ColorPaint.Layers(layers.toArray(ColorPaint[]::new), area);
    }

    /**
     * Limits a paint to the outline of a glyph.
     */
    @NotNull
    private ColorPaint clip(int glyph, @NotNull AffineTransform transform, @NotNull ColorPaint content) {
        if (content.area().isEmpty() || !this.reserve(0)) return ColorPaint.NOTHING;
        AffineTransform outlineTransform = new AffineTransform(transform);
        outlineTransform.scale(1.0, -1.0);
        return this.clip(ColorShape.create(this.outlines.apply(glyph), outlineTransform), content);
    }

    @NotNull
    private ColorPaint clip(@NotNull ColorShape shape, @NotNull ColorPaint content) {
        Area area = shape.area().intersect(content.area());
        return (area.isEmpty() || !this.reserve(shape.memorySize())) ? ColorPaint.NOTHING : new ColorPaint.Clip(shape, content, area);
    }

    /**
     * Finds the record of a glyph in a sorted list. In both versions, records start with the glyph and have the same size.
     *
     * @return where the record starts, or -1 if there is none
     */
    private int findRecord(int records, int count, int glyph) {
        int low = 0;
        int high = count - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int record = records + (middle * BASE_GLYPH_SIZE);
            int recordGlyph = this.readUnsignedShort(record);
            if (recordGlyph == glyph) return record;
            if (recordGlyph < glyph) {
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return -1;
    }

    private int readUnsignedShort(int position) {
        return this.data.getShort(position) & 0xFFFF;
    }

    private int readOffset(int position) {
        return (this.readUnsignedShort(position) << 8) | (this.data.get(position + 2) & 0xFF);
    }

    /**
     * A number with 14 bits behind the point.
     */
    private float readFraction(int position) {
        return this.data.getShort(position) / 16384.0F;
    }

    /**
     * A number with 16 bits behind the point.
     */
    private double readFixed(int position) {
        return this.data.getInt(position) / 65536.0;
    }

    /**
     * An angle in radians. In the font, 1 is half a rotation.
     */
    private double readAngle(int position) {
        return this.readFraction(position) * Math.PI;
    }

}
