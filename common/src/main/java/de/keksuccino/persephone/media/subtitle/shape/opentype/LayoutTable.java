package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The part that <code>GSUB</code> and <code>GPOS</code> have in common: which features a font has for a script and a language, and which lookups they consist of. Not thread-safe.
 */
public final class LayoutTable {

    /** The tag <code>DFLT</code>, which is the entry of a font for all scripts that it doesn't list. So if the text of a certain script gets it, the font doesn't know that script. */
    public static final int DEFAULT_SCRIPT = OpenTypeTags.of("DFLT");
    private static final int DEFAULT_SCRIPT_LOWER_CASE = OpenTypeTags.of("dflt");
    private static final int LATIN_SCRIPT = OpenTypeTags.of("latn");
    private static final int NO_FEATURE = 0xFFFF;
    /** Much more than any good font has. In broken ones, the same few bytes can look like thousands of lookups with thousands of subtables each. */
    private static final int MAX_FEATURE_LOOKUPS = 4096;
    private static final int MAX_SUBTABLES = 1 << 16;
    private static final int MAX_COVERAGE_ENTRIES = 1 << 23;

    final FontTable table;
    /** If it's <code>GPOS</code>. */
    final boolean positioning;
    private final int scripts;
    private final int features;
    private final int lookupList;
    private final Lookup[] lookups;
    /** How much the lookups may still read, see {@link Lookup}. */
    int remainingSubtables = MAX_SUBTABLES;
    int remainingCoverageEntries = MAX_COVERAGE_ENTRIES;

    public LayoutTable(@NotNull FontTable table, boolean positioning) {
        this.table = table;
        this.positioning = positioning;
        boolean valid = this.isValid();
        this.scripts = valid ? table.u16(4) : 0;
        this.features = valid ? table.u16(6) : 0;
        this.lookupList = valid ? table.u16(8) : 0;
        this.lookups = new Lookup[(this.lookupList == 0) ? 0 : table.u16(this.lookupList)];
    }

    /**
     * If the version of the table is known. Everything is empty otherwise.
     */
    public boolean isValid() {
        return this.table.u16(0) == 1;
    }

    /**
     * Finds the script to use. Fonts that don't have it often have one for everything else.
     *
     * @param tags The possible tags of the script, the best one first.
     * @return The tag that the font has, or 0 if there is nothing to use. {@link #DEFAULT_SCRIPT} and <code>latn</code> can also mean that the font doesn't know the script.
     */
    int chooseScript(int[] tags) {
        for (int tag : tags) {
            if (this.findScript(tag) != 0) {
                return tag;
            }
        }
        if (this.findScript(DEFAULT_SCRIPT) != 0) {
            return DEFAULT_SCRIPT;
        }
        // Mistakes that are common enough to support them
        if (this.findScript(DEFAULT_SCRIPT_LOWER_CASE) != 0) {
            return DEFAULT_SCRIPT_LOWER_CASE;
        }
        return (this.findScript(LATIN_SCRIPT) != 0) ? LATIN_SCRIPT : 0;
    }

    private int findScript(int tag) {
        return this.findRecord(this.scripts, tag);
    }

    /**
     * Searches in a list of records with a tag and an offset, which starts with the number of them.
     */
    private int findRecord(int list, int tag) {
        if (list == 0) {
            return 0;
        }
        int count = this.table.u16(list);
        for (int i = 0; i < count; i++) {
            if (this.table.i32(list + 2 + i * 6) == tag) {
                return GlyphSets.resolve(this.table, list, list + 6 + i * 6);
            }
        }
        return 0;
    }

    /**
     * Finds the list of features that a font has for a language, which is called LangSys in the specification.
     *
     * @param scriptTag The result of {@link #chooseScript(int[])}.
     * @param languages The possible tags of the language, the best one first.
     * @return Where the list starts. If the font has nothing special for the language, it's the default list of the script. 0 if there is none.
     */
    int findLanguage(int scriptTag, int[] languages) {
        int script = (scriptTag == 0) ? 0 : this.findScript(scriptTag);
        if (script == 0) {
            return 0;
        }
        int count = this.table.u16(script + 2);
        for (int tag : languages) {
            for (int i = 0; i < count; i++) {
                if (this.table.i32(script + 4 + i * 6) == tag) {
                    return GlyphSets.resolve(this.table, script, script + 8 + i * 6);
                }
            }
        }
        return GlyphSets.resolve(this.table, script, script);
    }

    /**
     * The number of the feature that the font always wants to have, or -1.
     *
     * @param language The result of {@link #findLanguage(int, int[])}, not a tag.
     */
    int getRequiredFeature(int language) {
        int feature = (language == 0) ? NO_FEATURE : this.table.u16(language + 2);
        return (feature == NO_FEATURE) ? -1 : feature;
    }

    int getFeatureTag(int feature) {
        return (this.features == 0 || feature >= this.table.u16(this.features)) ? 0 : this.table.i32(this.features + 2 + feature * 6);
    }

    /**
     * Finds a feature by its tag.
     *
     * @param language The result of {@link #findLanguage(int, int[])}, not a tag.
     * @return The number of the feature, or -1 if the language doesn't have it.
     */
    int findFeature(int language, int tag) {
        if (language == 0) {
            return -1;
        }
        int count = this.table.u16(language + 4);
        for (int i = 0; i < count; i++) {
            int feature = this.table.u16(language + 6 + i * 2);
            if (this.getFeatureTag(feature) == tag) {
                return feature;
            }
        }
        return -1;
    }

    /**
     * The numbers of the lookups of a feature. Those that don't exist are left out.
     */
    int[] getFeatureLookups(int feature) {
        int offset = (feature < 0 || feature >= this.table.u16(this.features)) ? 0 : GlyphSets.resolve(this.table, this.features, this.features + 6 + feature * 6);
        if (offset == 0) {
            return new int[0];
        }
        int[] result = new int[Math.min(this.table.u16(offset + 2), MAX_FEATURE_LOOKUPS)];
        int count = 0;
        for (int i = 0; i < result.length; i++) {
            int lookup = this.table.u16(offset + 4 + i * 2);
            if (lookup < this.lookups.length) {
                result[count++] = lookup;
            }
        }
        return (count == result.length) ? result : Arrays.copyOf(result, count);
    }

    /**
     * Reads a lookup when it's needed for the first time.
     *
     * @return Null if it doesn't exist.
     */
    Lookup getLookup(int index) {
        if (index >= this.lookups.length) {
            return null;
        }
        Lookup lookup = this.lookups[index];
        if (lookup == null) {
            lookup = new Lookup(this, GlyphSets.resolve(this.table, this.lookupList, this.lookupList + 2 + index * 2));
            this.lookups[index] = lookup;
        }
        return lookup;
    }

}
