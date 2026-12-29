package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import org.jetbrains.annotations.NotNull;

/**
 * The <code>trak</code> table: how much space there is between letters, depending on the size of the text. There can be several tracks, from tight to loose. 0 is the normal one.
 */
public final class Tracking {

    /** The size that text without a size in points has. */
    private static final int SIZE = 12 << 16;

    /**
     * Reads the space behind every letter for normal horizontal text, in units of the font.
     */
    public static int read(@NotNull FontTable table) {
        int data = table.u16(6);
        if (data == 0) {
            return 0;
        }
        int count = table.u16(data);
        // The tracks that are the nearest ones to the normal one on both sides
        int lower = -1;
        int upper = -1;
        for (int i = 0; i < count; i++) {
            int entry = data + 8 + i * 8;
            int track = table.i32(entry);
            if (track <= 0 && (lower < 0 || track > table.i32(lower))) {
                lower = entry;
            }
            if (track >= 0 && (upper < 0 || track < table.i32(upper))) {
                upper = entry;
            }
        }
        if (lower < 0 && upper < 0) {
            return 0;
        }
        lower = (lower < 0) ? upper : lower;
        upper = (upper < 0) ? lower : upper;
        int start = table.i32(lower);
        double lowerValue = readTrack(table, data, lower);
        return (int) Math.round(lowerValue + (readTrack(table, data, upper) - lowerValue) * interpolate(start, table.i32(upper), 0));
    }

    private static double readTrack(FontTable table, int data, int entry) {
        int count = table.u16(data + 2);
        int sizes = table.i32(data + 4);
        int values = table.u16(entry + 6);
        int i = 0;
        while (i < count - 1 && table.i32(sizes + i * 4) < SIZE) {
            i++;
        }
        int value = table.s16(values + i * 2);
        if (i == 0 || table.i32(sizes + i * 4) < SIZE) {
            return value;
        }
        int previous = table.s16(values + i * 2 - 2);
        return previous + (value - previous) * interpolate(table.i32(sizes + i * 4 - 4), table.i32(sizes + i * 4), SIZE);
    }

    /**
     * Where a number is between two others, from 0 to 1.
     */
    private static double interpolate(int start, int end, int number) {
        return (end <= start) ? 0.0D : ((double) number - start) / ((double) end - start);
    }

    private Tracking() {
    }

}
