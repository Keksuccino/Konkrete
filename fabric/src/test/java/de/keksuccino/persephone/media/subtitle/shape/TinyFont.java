package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.font.FontSource;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Makes fonts for tests that consist of a few characters and hand-written layout tables. The glyph of a character is its place in the list of characters, starting with 1. All glyphs are boxes from (0, 0)
 * to (400, 500) with an advance of 500. One font unit is {@link #SCALE} units of the shaper.
 */
public final class TinyFont {

    public static final int SCALE = 16;

    private final int[] characters;
    private final int glyphCount;
    private final int[] advances;
    private final int[][] boxes;
    private final Map<String, byte[]> tables = new TreeMap<>();
    private OpenTypeFont font;

    /**
     * @param extraGlyphs The number of glyphs without a character, which come behind the other ones.
     */
    public TinyFont(String characters, int extraGlyphs) {
        this.characters = characters.codePoints().toArray();
        this.glyphCount = 1 + this.characters.length + extraGlyphs;
        this.advances = new int[this.glyphCount];
        this.boxes = new int[this.glyphCount][];
        Arrays.fill(this.advances, 500);
        Arrays.fill(this.boxes, new int[] {0, 0, 400, 500});
    }

    public static byte[] shorts(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 2);
        for (int value : values) buffer.putShort((short) value);
        return buffer.array();
    }

    public static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        for (byte[] part : parts) stream.writeBytes(part);
        return stream.toByteArray();
    }

    /**
     * A coverage table in format 1. The glyphs have to be sorted.
     */
    public static byte[] coverage(int... glyphs) {
        return concat(shorts(1, glyphs.length), shorts(glyphs));
    }

    /**
     * A lookup with one subtable.
     */
    public static byte[] lookup(int type, int flags, byte[]... subtableParts) {
        return concat(shorts(type, flags, 1, 8), concat(subtableParts));
    }

    /**
     * Adds <code>GSUB</code> or <code>GPOS</code>.
     *
     * @param script The only script of the table.
     * @param features The tag of every feature with the numbers of its lookups, like <code>liga 0 2</code>.
     */
    public TinyFont layout(String table, String script, String[] features, byte[]... lookups) {
        int count = features.length;
        byte[] scriptList = concat(shorts(1), tag(script), shorts(8, 4, 0, 0, 0xFFFF, count));
        byte[] indices = shorts(IntStream.range(0, count).toArray());
        byte[] featureRecords = shorts(count);
        byte[] featureTables = new byte[0];
        for (String feature : features) {
            int[] numbers = Arrays.stream(feature.substring(4).trim().split(" ")).mapToInt(Integer::parseInt).toArray();
            featureRecords = concat(featureRecords, tag(feature.substring(0, 4)), shorts(2 + count * 6 + featureTables.length));
            featureTables = concat(featureTables, shorts(0, numbers.length), shorts(numbers));
        }
        byte[] lookupOffsets = shorts(lookups.length);
        int offset = 2 + lookups.length * 2;
        for (byte[] lookup : lookups) {
            lookupOffsets = concat(lookupOffsets, shorts(offset));
            offset += lookup.length;
        }
        int featureStart = 10 + scriptList.length + indices.length;
        int lookupStart = featureStart + featureRecords.length + featureTables.length;
        return this.table(table, concat(shorts(1, 0, 10, featureStart, lookupStart), scriptList, indices, featureRecords, featureTables, lookupOffsets, concat(lookups)));
    }

    public TinyFont table(String tag, byte[] data) {
        this.tables.put(tag, data);
        return this;
    }

    public TinyFont advance(int glyph, int advance) {
        this.advances[glyph] = advance;
        return this;
    }

    public TinyFont box(int glyph, int left, int bottom, int right, int top) {
        this.boxes[glyph] = new int[] {left, bottom, right, top};
        return this;
    }

    private static byte[] tag(String tag) {
        return Arrays.copyOf((tag + "  ").getBytes(StandardCharsets.US_ASCII), 4);
    }

    private static byte[] ints(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 4);
        for (int value : values) buffer.putInt(value);
        return buffer.array();
    }

    private void addBasicTables() {
        this.table("head", concat(new byte[18], shorts(1000), new byte[34]));
        this.table("hhea", concat(new byte[4], shorts(800, -224), new byte[26], shorts(this.glyphCount)));
        this.table("maxp", concat(ints(0x10000), shorts(this.glyphCount), new byte[26]));
        this.table("OS/2", concat(new byte[68], shorts(800, -224, 0, 800, 224), new byte[18]));
        byte[] metrics = new byte[0];
        byte[] outlines = new byte[0];
        int[] offsets = new int[this.glyphCount + 1];
        for (int glyph = 0; glyph < this.glyphCount; glyph++) {
            int[] box = this.boxes[glyph];
            int width = box[2] - box[0];
            int height = box[3] - box[1];
            metrics = concat(metrics, shorts(this.advances[glyph], box[0]));
            outlines = concat(outlines, shorts(1), shorts(box), shorts(3, 0, 0x0101, 0x0101, box[0], 0, width, 0, box[1], height, 0, -height));
            offsets[glyph + 1] = outlines.length / 2;
        }
        this.table("hmtx", metrics).table("glyf", outlines).table("loca", shorts(offsets));
        int[] order = IntStream.range(0, this.characters.length).boxed().sorted((a, b) -> Integer.compare(this.characters[a], this.characters[b])).mapToInt(i -> i).toArray();
        byte[] groups = new byte[0];
        for (int i : order) groups = concat(groups, ints(this.characters[i], this.characters[i], i + 1));
        this.table("cmap", concat(shorts(0, 1, 3, 10), ints(12), shorts(12, 0), ints(16 + groups.length, 0, order.length), groups));
    }

    public byte[] build() {
        this.addBasicTables();
        byte[] header = concat(ints(0x10000), shorts(this.tables.size(), 0, 0, 0));
        byte[] data = new byte[0];
        for (Map.Entry<String, byte[]> table : this.tables.entrySet()) {
            header = concat(header, tag(table.getKey()), ints(0, 12 + this.tables.size() * 16 + data.length, table.getValue().length));
            // Tables start at multiples of 4
            data = concat(data, table.getValue(), new byte[-table.getValue().length & 3]);
        }
        return concat(header, data);
    }

    public OpenTypeFont font() {
        if (this.font == null) this.font = OpenTypeFont.readAll(FontSource.of("tiny", this.build())).get(0);
        return this.font;
    }

    private GlyphRun shape(String text, boolean kerning, boolean ligatures) {
        int[] codepoints = text.codePoints().toArray();
        Character.UnicodeScript[] scripts = new Character.UnicodeScript[codepoints.length];
        BidiText.resolveScripts(codepoints, 0, codepoints.length, scripts);
        GlyphRun run = new GlyphRun();
        boolean rightToLeft = BidiText.hasRightToLeft(codepoints, 0, codepoints.length);
        new TextShaper().shape(this.font(), codepoints, 0, codepoints.length, 0, codepoints.length, scripts[0], null, rightToLeft, false, kerning, ligatures, run);
        return run;
    }

    /**
     * Shapes a text in the direction of its script.
     *
     * @return The glyphs from left to right.
     */
    public String getGlyphs(String text) {
        return this.getGlyphs(text, true);
    }

    public String getGlyphs(String text, boolean ligatures) {
        GlyphRun run = this.shape(text, true, ligatures);
        return Arrays.stream(run.glyph, 0, run.length).mapToObj(String::valueOf).collect(Collectors.joining(" "));
    }

    /**
     * @return All glyphs from left to right. Behind the number of a glyph is <code>+</code> with its advance if it's not 500, and <code>@</code> with its offsets if it has any, in font units.
     */
    public String getPositions(String text) {
        return this.getPositions(text, true);
    }

    public String getPositions(String text, boolean kerning) {
        GlyphRun run = this.shape(text, kerning, true);
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < run.length; i++) {
            result.append((i == 0) ? "" : " ").append(run.glyph[i]);
            if (run.advanceX[i] != 500 * SCALE) result.append('+').append(run.advanceX[i] / SCALE);
            if (run.offsetX[i] != 0 || run.offsetY[i] != 0) result.append('@').append(run.offsetX[i] / SCALE).append(',').append(run.offsetY[i] / SCALE);
        }
        return result.toString();
    }

    /**
     * @return The number of the character that every glyph belongs to.
     */
    public String getClusters(String text) {
        GlyphRun run = this.shape(text, true, true);
        return Arrays.stream(run.cluster, 0, run.length).mapToObj(String::valueOf).collect(Collectors.joining(" "));
    }

}
