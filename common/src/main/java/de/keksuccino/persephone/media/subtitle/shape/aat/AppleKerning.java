package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.Attachments;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The positions in fonts of Apple: the <code>kerx</code> table, which they have instead of <code>GPOS</code>, and the state tables in their version of <code>kern</code>. Not thread-safe.
 */
public final class AppleKerning {

    /** The formats without states: sorted pairs, and two kinds of tables with a class for every glyph. */
    private static final int PAIRS = 0;
    private static final int CLASSES = 2;
    private static final int INDEXED_CLASSES = 6;

    /** Flags of a subtable, which are called coverage in the specification. This one: it's only for vertical text. */
    private static final int VERTICAL = 0x80;
    /** Moves glyphs up and down instead of along the line, which is how these fonts place their marks. */
    private static final int CROSS_STREAM = 0x40;
    /** Only for variable fonts. */
    private static final int VARIATION = 0x20;
    /** Goes through the glyphs from right to left on the screen. Only exists in <code>kerx</code>. */
    private static final int BACKWARDS = 0x10;

    private static final int MAX_SUBTABLES = 256;

    /**
     * @param states Null for pairs and classes.
     * @param left The classes of the left glyph in a pair.
     */
    private record Subtable(int start, int format, int coverage, StateTable states, LookupTable left, LookupTable right) {
    }

    private final FontTable table;
    /** If it's the <code>kerx</code> table. */
    private final boolean extended;
    private final List<Subtable> subtables = new ArrayList<>();
    private final KerningMachine machine;

    private AppleKerning(FontTable table, boolean extended, FontTable anchors) {
        this.table = table;
        this.extended = extended;
        this.machine = new KerningMachine(new AnchorPoints(anchors));
        int start = 8;
        for (int i = Math.min(table.i32(4), MAX_SUBTABLES); i > 0 && start > 0 && start < table.length(); i--) {
            int coverage = table.u8(start + 4);
            if ((coverage & (VERTICAL | VARIATION)) == 0) {
                this.addSubtable(start, coverage);
            }
            start += Math.max(8, table.i32(start));
        }
    }

    /**
     * Reads the <code>kerx</code> table.
     *
     * @param table The <code>kerx</code> table, or null if the font has none.
     * @param anchors The <code>ankr</code> table, or null if the font has none.
     * @return Null if the font has no <code>kerx</code> table, or one with an unknown version. A table where no subtable can be used isn't null, so it can still get used instead of <code>GPOS</code>.
     */
    @Nullable
    public static AppleKerning ofKerx(@Nullable FontTable table, @Nullable FontTable anchors) {
        return (table == null || table.u16(0) < 2 || table.u16(0) > 4) ? null : new AppleKerning(table, true, (anchors == null) ? new FontTable(new byte[0]) : anchors);
    }

    /**
     * Reads the state tables of the <code>kern</code> table, which only exist in the version of Apple.
     *
     * @param table The <code>kern</code> table, or null if the font has none.
     * @return Null if it has no state tables. The pairs in it are for {@link de.keksuccino.persephone.media.subtitle.shape.opentype.KerningTable}.
     */
    @Nullable
    public static AppleKerning ofKern(@Nullable FontTable table) {
        AppleKerning kerning = (table != null && table.u16(0) == 1) ? new AppleKerning(table, false, new FontTable(new byte[0])) : null;
        return (kerning == null || kerning.subtables.isEmpty()) ? null : kerning;
    }

    private void addSubtable(int start, int coverage) {
        FontTable table = this.table;
        int format = table.u8(start + (this.extended ? 7 : 5));
        int end = start + table.i32(start);
        if (!this.extended) {
            if (format == KerningMachine.CONTEXTUAL) {
                this.subtables.add(new Subtable(start, format, coverage, new StateTable(table, start + 8, end, false, 4, 0, 0x3FFF), null, null));
            }
            return;
        }
        int data = start + 12;
        switch (format) {
            case KerningMachine.CONTEXTUAL, KerningMachine.ANCHORS -> this.subtables.add(new Subtable(start, format, coverage, new StateTable(table, data, end, true, 6, 1, 0), null, null));
            case PAIRS -> this.addPairs(start, format, coverage, 0, 2);
            case CLASSES -> this.addPairs(start, format, coverage, data + 4, 2);
            case INDEXED_CLASSES -> this.addPairs(start, format, coverage, data + 8, hasLongValues(table, data) ? 4 : 2);
            default -> {
            }
        }
    }

    /**
     * @param classes Where the offsets of both class tables are, or 0.
     */
    private void addPairs(int start, int format, int coverage, int classes, int valueSize) {
        // Pairs always have the order on the screen, so the ones of the other direction don't count. No font has pairs that move up and down
        if ((coverage & (BACKWARDS | CROSS_STREAM)) == 0) {
            LookupTable left = (classes == 0) ? null : new LookupTable(this.table, start + this.table.i32(classes), valueSize);
            LookupTable right = (classes == 0) ? null : new LookupTable(this.table, start + this.table.i32(classes + 4), valueSize);
            this.subtables.add(new Subtable(start, format, coverage, null, left, right));
        }
    }

    private static boolean hasLongValues(FontTable table, int data) {
        return (table.i32(data) & 1) != 0;
    }

    /**
     * If the font moves glyphs up and down, which also places its marks.
     */
    public boolean hasCrossStream() {
        for (Subtable subtable : this.subtables) {
            if ((subtable.coverage & CROSS_STREAM) != 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Changes the distances between letters, and attaches marks to their letters.<br><br>
     *
     * The glyphs need their normal advances before, because the distances get added to them. The engine has to belong to the same buffer, and
     * {@link LookupEngine#startRun(OpenTypeFont, de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphDefinitions, boolean)} must have been called for the text. Afterwards,
     * {@link Attachments#resolve(GlyphBuffer, boolean)} has to follow, otherwise the marks end up in the wrong places.
     *
     * @param mask The bits of the feature <code>kern</code>, see {@link LookupEngine#applyKerning}. With 0, all distances between letters stay as they are, but marks still get their places.
     * @param backwards If the glyphs in the buffer go from right to left.
     */
    public void apply(@NotNull LookupEngine engine, @NotNull OpenTypeFont font, @NotNull GlyphBuffer buffer, int mask, boolean backwards) {
        KerningMachine machine = this.machine;
        machine.startText(buffer);
        machine.font = font;
        boolean connected = false;
        for (int i = 0; i < this.subtables.size(); i++) {
            Subtable subtable = this.subtables.get(i);
            boolean crossStream = (subtable.coverage & CROSS_STREAM) != 0;
            if (mask == 0 && subtable.format != KerningMachine.ANCHORS && !crossStream) {
                continue;
            }
            if (subtable.states == null) {
                engine.applyKerning((left, right) -> this.getKerning(subtable, left, right), mask, backwards);
                continue;
            }
            if (crossStream && !connected) {
                connected = true;
                for (int j = 0; j < buffer.length; j++) {
                    buffer.attachments[j] = Attachments.cursive(backwards ? 1 : -1);
                }
            }
            machine.run(subtable.format, subtable.states, this.extended, crossStream, (this.extended && (subtable.coverage & BACKWARDS) != 0) != backwards);
        }
    }

    private int getKerning(Subtable subtable, int left, int right) {
        FontTable table = this.table;
        int data = subtable.start + 12;
        if (subtable.format == PAIRS) {
            return this.findPair(data + 16, table.i32(data), left << 16 | right);
        }
        int index = subtable.left.get(left, 0) + subtable.right.get(right, 0);
        if (subtable.format == CLASSES) {
            // These classes already are offsets
            return table.s16(subtable.start + table.i32(data + 12) + index);
        }
        int values = subtable.start + table.i32(data + 16);
        return hasLongValues(table, data) ? table.i32(values + index * 4) : table.s16(values + index * 2);
    }

    private int findPair(int pairs, int count, int key) {
        int low = 0;
        int high = Math.min(count, this.table.length() / 6) - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int pair = pairs + middle * 6;
            int order = Integer.compareUnsigned(this.table.i32(pair), key);
            if (order == 0) {
                return this.table.s16(pair + 4);
            }
            if (order < 0) {
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return 0;
    }

}
