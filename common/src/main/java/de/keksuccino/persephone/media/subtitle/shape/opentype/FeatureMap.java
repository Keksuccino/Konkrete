package de.keksuccino.persephone.media.subtitle.shape.opentype;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The lookups that a font needs for a script, a language and a set of features, in the order in which they get applied. Doesn't change after building it.<br><br>
 *
 * Features can be on for single glyphs only. Every glyph has a mask for that, and every feature has one or several bits of it. All features that are always on share one bit.
 */
public final class FeatureMap {

    /** The mask of all features that are on for all glyphs. */
    public static final int GLOBAL_MASK = 0x80000000;
    /** The highest value of a feature. A feature with random forms has this one. */
    public static final int MAX_VALUE = 255;

    /** Options of a feature: it's on for all glyphs. */
    public static final int GLOBAL = 1;
    /** The shaper can do it itself if the font doesn't have it. */
    public static final int HAS_FALLBACK = 1 << 1;
    /** The lookups don't look through the zero width non-joiner, or the zero width joiner. */
    public static final int MANUAL_NON_JOINERS = 1 << 2;
    public static final int MANUAL_JOINERS = 1 << 3;
    /** Takes random forms if there are several. */
    public static final int RANDOM = 1 << 4;
    /** The lookups don't look at the glyphs of other syllables. */
    public static final int PER_SYLLABLE = 1 << 5;

    private static final int GLOBAL_SHIFT = 31;

    /** Null if the font doesn't have the table. */
    private final LayoutTable substitutions;
    private final LayoutTable positions;
    private final int positionScript;
    /** The lookups for every stage of the substitutions, sorted by their number. */
    private final Use[][] substitutionStages;
    private final Use[] positionUses;
    private final Entry[] entries;
    /** The features that are on for all glyphs, for {@link GlyphBuffer#masks}. */
    public final int initialMask;

    /**
     * A lookup with the settings of the features that need it.
     */
    public static final class Use {

        final int lookup;
        /** The glyphs that it's for have at least one of these bits. */
        int mask;
        boolean skipNonJoiners;
        boolean skipJoiners;
        final boolean random;
        final boolean perSyllable;

        /**
         * @param options The ones of the feature.
         */
        public Use(int lookup, int mask, int options) {
            this.lookup = lookup;
            this.mask = mask;
            this.skipNonJoiners = (options & MANUAL_NON_JOINERS) == 0;
            this.skipJoiners = (options & MANUAL_JOINERS) == 0;
            this.random = (options & RANDOM) != 0;
            this.perSyllable = (options & PER_SYLLABLE) != 0;
        }

    }

    private static final class Entry {

        private final int tag;
        private int options;
        private int value;
        private int defaultValue;
        private int stage;
        private int mask;
        /** If the font has the feature, and if <code>GPOS</code> has it. */
        private boolean found;
        private boolean inPositions;

        private Entry(int tag, int options, int value, int stage) {
            this.tag = tag;
            this.options = options;
            this.value = value;
            this.defaultValue = ((options & GLOBAL) != 0) ? value : 0;
            this.stage = stage;
        }

    }

    /**
     * Collects the features. The order of stages decides about the order of lookups. Inside of a stage, the font decides.
     */
    public static final class Builder {

        private final List<Entry> entries = new ArrayList<>();
        private int stage;
        private final LayoutTable substitutions;
        private final LayoutTable positions;
        private final int substitutionScript;
        private final int positionScript;
        /** Where the LangSys tables are, or 0. */
        private final int substitutionLanguage;
        private final int positionLanguage;

        /**
         * @param scripts From {@link OpenTypeTags#getScripts(Character.UnicodeScript)}.
         * @param languages From {@link OpenTypeTags#getLanguages(String)}.
         */
        public Builder(@Nullable LayoutTable substitutions, @Nullable LayoutTable positions, int @NotNull [] scripts, int @NotNull [] languages) {
            this.substitutions = substitutions;
            this.positions = positions;
            this.substitutionScript = (substitutions == null) ? 0 : substitutions.chooseScript(scripts);
            this.positionScript = (positions == null) ? 0 : positions.chooseScript(scripts);
            this.substitutionLanguage = (substitutions == null) ? 0 : substitutions.findLanguage(this.substitutionScript, languages);
            this.positionLanguage = (positions == null) ? 0 : positions.findLanguage(this.positionScript, languages);
        }

        /**
         * If the font has a feature, no matter if somebody added it.
         */
        public boolean fontHas(@NotNull String tag) {
            return this.findSubstitution(OpenTypeTags.of(tag)) >= 0 || this.findPosition(OpenTypeTags.of(tag)) >= 0;
        }

        private int findSubstitution(int tag) {
            return (this.substitutions == null) ? -1 : this.substitutions.findFeature(this.substitutionLanguage, tag);
        }

        private int findPosition(int tag) {
            return (this.positions == null) ? -1 : this.positions.findFeature(this.positionLanguage, tag);
        }

        /**
         * The script of <code>GSUB</code> that the font has, or 0. See {@link LayoutTable#DEFAULT_SCRIPT}.
         */
        public int getSubstitutionScript() {
            return this.substitutionScript;
        }

        /**
         * A feature that is on for all glyphs. If it's already there, the last value counts, but the first stage.
         */
        public void enable(@NotNull String tag, int options) {
            this.add(tag, options | GLOBAL, 1);
        }

        /**
         * A feature that is only on for the glyphs that have its mask.
         */
        public void add(@NotNull String tag, int options) {
            this.add(tag, options, 1);
        }

        public void add(@NotNull String tag, int options, int value) {
            this.entries.add(new Entry(OpenTypeTags.of(tag), options, value, this.stage));
        }

        public void disable(@NotNull String tag) {
            this.add(tag, GLOBAL, 0);
        }

        /**
         * Everything after that comes in the next stage.
         *
         * @return The number of the stage that ends here.
         */
        public int endStage() {
            return this.stage++;
        }

        @NotNull
        public FeatureMap build() {
            return new FeatureMap(this);
        }

        /**
         * Sorts the features and combines the ones that got added several times.
         */
        private Entry[] merge() {
            // The sort is stable, so features that are there several times keep their order
            Entry[] sorted = this.entries.toArray(new Entry[0]);
            Arrays.sort(sorted, (a, b) -> Integer.compareUnsigned(a.tag, b.tag));
            int count = 0;
            for (Entry entry : sorted) {
                Entry last = (count == 0) ? null : sorted[count - 1];
                if (last == null || last.tag != entry.tag) {
                    sorted[count++] = entry;
                    continue;
                }
                if ((entry.options & GLOBAL) != 0) {
                    last.options |= GLOBAL;
                    last.value = entry.value;
                    last.defaultValue = entry.defaultValue;
                } else {
                    last.options &= ~GLOBAL;
                    last.value = Math.max(last.value, entry.value);
                }
                last.options |= entry.options & HAS_FALLBACK;
                last.stage = Math.min(last.stage, entry.stage);
            }
            return Arrays.copyOf(sorted, count);
        }

    }

    private FeatureMap(Builder builder) {
        this.substitutions = builder.substitutions;
        this.positions = builder.positions;
        this.positionScript = builder.positionScript;
        Entry[] merged = builder.merge();
        int[] substitutionFeatures = new int[merged.length];
        int[] positionFeatures = new int[merged.length];
        int allGlyphs = GLOBAL_MASK;
        int nextBit = 0;
        for (int i = 0; i < merged.length; i++) {
            Entry entry = merged[i];
            substitutionFeatures[i] = builder.findSubstitution(entry.tag);
            positionFeatures[i] = builder.findPosition(entry.tag);
            entry.inPositions = positionFeatures[i] >= 0;
            entry.found = substitutionFeatures[i] >= 0 || entry.inPositions;
            if (entry.value == 0 || !entry.found && (entry.options & HAS_FALLBACK) == 0) {
                continue;
            }
            if ((entry.options & GLOBAL) != 0 && entry.value == 1) {
                entry.mask = GLOBAL_MASK;
                continue;
            }
            int bits = 32 - Integer.numberOfLeadingZeros(Math.min(entry.value, MAX_VALUE));
            if (nextBit + bits >= GLOBAL_SHIFT) {
                continue;
            }
            entry.mask = (1 << bits) - 1 << nextBit;
            allGlyphs |= entry.defaultValue << nextBit & entry.mask;
            nextBit += bits;
        }
        this.entries = merged;
        this.initialMask = allGlyphs;
        this.substitutionStages = new Use[builder.stage + 1][];
        for (int stage = 0; stage <= builder.stage; stage++) {
            this.substitutionStages[stage] = collectUses(this.substitutions, builder.substitutionLanguage, merged, substitutionFeatures, stage);
        }
        this.positionUses = collectUses(this.positions, builder.positionLanguage, merged, positionFeatures, -1);
    }

    /**
     * Finds the lookups of all features of a stage, without duplicates.
     *
     * @param stage -1 for all of them together.
     */
    private static Use[] collectUses(LayoutTable layout, int language, Entry[] entries, int[] features, int stage) {
        if (layout == null) {
            return new Use[0];
        }
        List<Use> uses = new ArrayList<>();
        int required = layout.getRequiredFeature(language);
        if (required >= 0) {
            // It comes first, except if it's one of the other features
            int requiredStage = 0;
            for (Entry entry : entries) {
                if (entry.tag == layout.getFeatureTag(required) && entry.value != 0) {
                    requiredStage = entry.stage;
                }
            }
            if (stage < 0 || stage == requiredStage) {
                for (int lookup : layout.getFeatureLookups(required)) {
                    uses.add(new Use(lookup, GLOBAL_MASK, 0));
                }
            }
        }
        for (int i = 0; i < entries.length; i++) {
            if (entries[i].mask != 0 && features[i] >= 0 && (stage < 0 || entries[i].stage == stage)) {
                for (int lookup : layout.getFeatureLookups(features[i])) {
                    uses.add(new Use(lookup, entries[i].mask, entries[i].options));
                }
            }
        }
        uses.sort((a, b) -> Integer.compare(a.lookup, b.lookup));
        List<Use> merged = new ArrayList<>(uses.size());
        for (Use use : uses) {
            Use last = merged.isEmpty() ? null : merged.get(merged.size() - 1);
            if (last != null && last.lookup == use.lookup) {
                last.mask |= use.mask;
                last.skipNonJoiners &= use.skipNonJoiners;
                last.skipJoiners &= use.skipJoiners;
            } else {
                merged.add(use);
            }
        }
        return merged.toArray(new Use[0]);
    }

    public int getStageCount() {
        return this.substitutionStages.length;
    }

    /**
     * Applies the substitutions of one stage.
     */
    public void substitute(@NotNull LookupEngine engine, int stage) {
        for (Use use : this.substitutionStages[stage]) {
            engine.apply(this.substitutions, use);
        }
    }

    public void position(@NotNull LookupEngine engine) {
        for (Use use : this.positionUses) {
            engine.apply(this.positions, use);
        }
    }

    /**
     * The script of <code>GPOS</code> that the font has, or 0. See {@link LayoutTable#DEFAULT_SCRIPT}.
     */
    public int getPositionScript() {
        return this.positionScript;
    }

    /**
     * The bits of a feature for {@link GlyphBuffer#masks}. 0 if it's off or missing.
     */
    public int getMask(@NotNull String tag) {
        Entry entry = this.findEntry(tag);
        return (entry == null) ? 0 : entry.mask;
    }

    /**
     * If the shaper has to do a feature itself, because it's on, but the font doesn't have it.
     */
    public boolean needsFallback(@NotNull String tag) {
        Entry entry = this.findEntry(tag);
        return entry != null && entry.mask != 0 && !entry.found;
    }

    /**
     * If <code>GPOS</code> has a feature for this script and language that also is on.
     */
    public boolean hasPositionFeature(@NotNull String tag) {
        Entry entry = this.findEntry(tag);
        return entry != null && entry.mask != 0 && entry.inPositions;
    }

    /**
     * If any lookup in the stage of a feature has a rule for exactly this sequence of glyphs.
     *
     * @param count How many glyphs of the array count.
     * @param withoutContext If rules that also need glyphs in front of the sequence or behind it don't count.
     */
    public boolean wouldSubstitute(@NotNull String tag, int @NotNull [] glyphs, int count, boolean withoutContext) {
        Entry entry = this.findEntry(tag);
        if (entry == null || entry.mask == 0 || this.substitutions == null) {
            return false;
        }
        SubstitutionTester tester = new SubstitutionTester(this.substitutions.table, glyphs, count, withoutContext);
        for (Use use : this.substitutionStages[entry.stage]) {
            Lookup lookup = this.substitutions.getLookup(use.lookup);
            if (lookup != null && tester.matches(lookup)) {
                return true;
            }
        }
        return false;
    }

    private Entry findEntry(String tag) {
        int value = OpenTypeTags.of(tag);
        for (Entry entry : this.entries) {
            if (entry.tag == value) {
                return entry;
            }
        }
        return null;
    }

}
