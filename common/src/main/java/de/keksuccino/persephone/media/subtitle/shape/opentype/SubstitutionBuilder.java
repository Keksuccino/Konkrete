package de.keksuccino.persephone.media.subtitle.shape.opentype;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Makes a <code>GSUB</code> table with simple lookups for fonts that don't have one. Every lookup has a single subtable. It only has the list of lookups, no features.<br><br>
 *
 * Glyphs that the font doesn't have must be 0. Everything with them is left out.
 */
public final class SubstitutionBuilder {

    private static final int HEADER_SIZE = 10;
    private static final int LOOKUP_HEADER_SIZE = 8;

    private final List<byte[]> lookups = new ArrayList<>();
    /** Coverage tables have to be sorted by the glyph. */
    private final Map<Integer, Integer> singles = new TreeMap<>();
    /** For every first glyph its ligatures: the ligature itself, and then all components behind the first one. */
    private final Map<Integer, List<int[]>> ligatures = new TreeMap<>();

    public void addSingle(int glyph, int replacement) {
        if (glyph != 0 && replacement != 0 && glyph != replacement) {
            this.singles.put(glyph, replacement);
        }
    }

    /**
     * Ligatures with the same first glyph get tried in the order in which they were added.
     */
    public void addLigature(int ligature, int... components) {
        int[] entry = components.clone();
        entry[0] = ligature;
        for (int i = 0; i < components.length; i++) {
            if (components[i] == 0 || entry[i] == 0) {
                return;
            }
        }
        this.ligatures.computeIfAbsent(components[0], key -> new ArrayList<>()).add(entry);
    }

    /**
     * Makes a lookup out of all single substitutions that were added.
     *
     * @return The number of the lookup.
     */
    public int finishSingles(boolean ignoreMarks) {
        Output output = startLookup(1, ignoreMarks);
        int count = this.singles.size();
        // Format 2: the substitutes, and then the coverage table
        output.u16(2);
        output.u16(6 + count * 2);
        output.u16(count);
        this.singles.values().forEach(output::u16);
        writeCoverage(output, this.singles);
        this.singles.clear();
        return this.addLookup(output);
    }

    /**
     * Makes a lookup out of all ligatures that were added.
     *
     * @return The number of the lookup.
     */
    public int finishLigatures(boolean ignoreMarks) {
        Output output = startLookup(4, ignoreMarks);
        int count = this.ligatures.size();
        int coverageSize = 4 + count * 2;
        output.u16(1);
        output.u16(6 + count * 2);
        output.u16(count);
        // The ligature sets are behind the coverage table
        int offset = 6 + count * 2 + coverageSize;
        for (List<int[]> set : this.ligatures.values()) {
            output.u16(offset);
            offset += 2 + set.size() * 2;
            for (int[] ligature : set) {
                offset += 2 + ligature.length * 2;
            }
        }
        writeCoverage(output, this.ligatures);
        for (List<int[]> set : this.ligatures.values()) {
            output.u16(set.size());
            int ligatureOffset = 2 + set.size() * 2;
            for (int[] ligature : set) {
                output.u16(ligatureOffset);
                ligatureOffset += 2 + ligature.length * 2;
            }
            for (int[] ligature : set) {
                output.u16(ligature[0]);
                output.u16(ligature.length);
                for (int i = 1; i < ligature.length; i++) {
                    output.u16(ligature[i]);
                }
            }
        }
        this.ligatures.clear();
        return this.addLookup(output);
    }

    private static Output startLookup(int type, boolean ignoreMarks) {
        Output output = new Output();
        output.u16(type);
        output.u16(ignoreMarks ? GlyphBuffer.MARK : 0);
        output.u16(1);
        output.u16(LOOKUP_HEADER_SIZE);
        return output;
    }

    private static void writeCoverage(Output output, Map<Integer, ?> glyphs) {
        output.u16(1);
        output.u16(glyphs.size());
        glyphs.keySet().forEach(output::u16);
    }

    private int addLookup(Output output) {
        this.lookups.add(output.toByteArray());
        return this.lookups.size() - 1;
    }

    /**
     * @return A complete table for {@link LayoutTable}.
     */
    public byte[] build() {
        Output output = new Output();
        // Version 1.0, no scripts and no features
        output.u16(1);
        output.u16(0);
        output.u16(0);
        output.u16(0);
        output.u16(HEADER_SIZE);
        output.u16(this.lookups.size());
        int offset = 2 + this.lookups.size() * 2;
        for (byte[] lookup : this.lookups) {
            output.u16(offset);
            offset += lookup.length;
        }
        this.lookups.forEach(output::writeBytes);
        return output.toByteArray();
    }

    private static final class Output extends ByteArrayOutputStream {

        private void u16(int value) {
            this.write(value >> 8);
            this.write(value);
        }

    }

}
