package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphDigest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The <code>morx</code> table, which fonts of Apple have instead of <code>GSUB</code>: chains of subtables that change the glyphs of a text one after another. They also do what the special shapers of the
 * scripts do for other fonts, for example moving vowels in front of their letter. Not thread-safe.
 */
public final class Metamorphosis {

    /** Flags of a subtable, which are called coverage in the specification. The lowest byte is the type of the subtable. This one: it's only for vertical text. */
    private static final int VERTICAL = 0x80000000;
    /** Goes through the glyphs from right to left on the screen. Together with {@link #LOGICAL}, from the end of the text to its start. */
    private static final int BACKWARDS = 0x40000000;
    /** For horizontal and for vertical text, no matter if {@link #VERTICAL} is set. */
    private static final int BOTH_DIRECTIONS = 0x20000000;
    /** The direction of {@link #BACKWARDS} is the one of the text, and not the one on the screen. */
    private static final int LOGICAL = 0x10000000;
    /** The only type without states. */
    private static final int NONCONTEXTUAL = 4;

    /** Types of features. */
    private static final int LIGATURES = 1;
    private static final int VERTICAL_FORMS = 4;
    private static final int VERTICAL_KANA = 34;
    private static final int LANGUAGE = 39;
    /** The flag of features that only have one setting at a time. */
    private static final int EXCLUSIVE = 0x8000;

    private static final int MAX_CHAINS = 64;
    private static final int MAX_SUBTABLES = 1024;
    /** An invisible character. */
    private static final int WORD_JOINER = 0x2060;

    /**
     * @param features It's on if one of these bits is set in the flags of its chain.
     * @param states Null for simple replacements.
     * @param starters The glyphs that it needs for doing something.
     */
    private record Subtable(int chain, int coverage, int features, StateTable states, LookupTable replacements, GlyphDigest starters) {
    }

    private final FontTable table;
    private final FontTable features;
    private final FontTable languages;
    /** Where the chains start. */
    private final int[] chains;
    private final List<Subtable> subtables = new ArrayList<>();
    private final SubstitutionMachine machine = new SubstitutionMachine();

    private Metamorphosis(FontTable table, FontTable features, FontTable languages) {
        this.table = table;
        this.features = features;
        this.languages = languages;
        this.chains = new int[Math.min(Math.max(0, table.i32(4)), MAX_CHAINS)];
        int chain = 8;
        for (int i = 0; i < this.chains.length; i++) {
            this.chains[i] = chain;
            int subtable = chain + 16 + table.i32(chain + 8) * 12;
            for (int j = table.i32(chain + 12); j > 0 && subtable > 0 && subtable < table.length() && this.subtables.size() < MAX_SUBTABLES; j--) {
                this.addSubtable(i, subtable);
                subtable += Math.max(12, table.i32(subtable));
            }
            chain += Math.max(16, table.i32(chain + 4));
        }
    }

    /**
     * Reads the <code>morx</code> table.
     *
     * @param table The <code>morx</code> table, or null if the font has none.
     * @param features The <code>feat</code> table, which lists the features of the font and their settings, or null if the font has none.
     * @param languages The <code>ltag</code> table, which lists the languages with forms of their own, or null if the font has none.
     * @return Null if the font has no <code>morx</code> table, or one with an unknown version. Otherwise, the font never uses its <code>GSUB</code> table, even if nothing in this one can be used.
     */
    @Nullable
    public static Metamorphosis of(@Nullable FontTable table, @Nullable FontTable features, @Nullable FontTable languages) {
        return (table == null || table.u16(0) < 1 || table.u16(0) > 3) ? null : new Metamorphosis(table, features, languages);
    }

    private void addSubtable(int chain, int start) {
        int coverage = this.table.i32(start + 4);
        if ((coverage & (VERTICAL | BOTH_DIRECTIONS)) == VERTICAL) {
            return;
        }
        int data = start + 12;
        int end = start + this.table.i32(start);
        int features = this.table.i32(start + 8);
        StateTable states = switch (coverage & 0xFF) {
            case SubstitutionMachine.REARRANGEMENT -> new StateTable(this.table, data, end, true, 4, 0, 0x200F);
            case SubstitutionMachine.CONTEXTUAL -> new StateTable(this.table, data, end, true, 8, 2, 0);
            case SubstitutionMachine.INSERTION -> new StateTable(this.table, data, end, true, 8, 2, 0x3FF);
            case SubstitutionMachine.LIGATURE -> new StateTable(this.table, data, end, true, 6, 0, 0x2000);
            default -> null;
        };
        if (states != null) {
            this.subtables.add(new Subtable(chain, coverage, features, states, null, states.starters));
        } else if ((coverage & 0xFF) == NONCONTEXTUAL) {
            LookupTable replacements = new LookupTable(this.table, data, 2);
            GlyphDigest starters = new GlyphDigest();
            replacements.collectGlyphs(starters, Math.min(end, this.table.length()), glyph -> true);
            this.subtables.add(new Subtable(chain, coverage, features, null, replacements, starters));
        }
    }

    /**
     * Finds out what's on for a text. Fonts have their own defaults, so this only looks for the few features that the text can change.
     *
     * @param language Like in {@link java.util.Locale#toLanguageTag()}.
     * @return The flags of every chain, for {@link #apply(GlyphBuffer, int[], boolean)}.
     */
    public int @NotNull [] getFlags(boolean vertical, boolean ligatures, @Nullable String language) {
        int[] flags = new int[this.chains.length];
        for (int i = 0; i < flags.length; i++) {
            int chain = this.chains[i];
            flags[i] = this.table.i32(chain);
            int feature = chain + 16;
            int end = Math.min(this.table.length(), chain + this.table.i32(chain + 4));
            for (int j = this.table.i32(chain + 8); j > 0 && feature < end; j--) {
                if (this.isWanted(this.table.u16(feature), this.table.u16(feature + 2), vertical, ligatures, language)) {
                    flags[i] = flags[i] & this.table.i32(feature + 8) | this.table.i32(feature + 4);
                }
                feature += 12;
            }
        }
        return flags;
    }

    private boolean isWanted(int type, int setting, boolean vertical, boolean ligatures, String language) {
        if (type == LANGUAGE) {
            return language != null && this.isLanguage(setting - 1, language);
        }
        int feature = (type == LIGATURES || type == VERTICAL_FORMS || type == VERTICAL_KANA) ? this.findFeature(type) : 0;
        return feature != 0 && switch (type) {
            // The normal ligatures, and the ones that depend on their neighbors
            case LIGATURES -> setting == (ligatures ? 2 : 3) && (this.features.u16(feature + 8) & EXCLUSIVE) == 0 || setting == (ligatures ? 18 : 19);
            case VERTICAL_FORMS -> setting == (vertical ? 0 : 1);
            default -> setting == (vertical ? 2 : 3);
        };
    }

    /**
     * @return Where a feature with at least one setting is in the table, or 0.
     */
    private int findFeature(int type) {
        int count = (this.features == null) ? 0 : Math.min(this.features.u16(4), this.features.length() / 12);
        for (int i = 0; i < count; i++) {
            int feature = 12 + i * 12;
            if (this.features.u16(feature) == type) {
                return (this.features.u16(feature + 2) == 0) ? 0 : feature;
            }
        }
        return 0;
    }

    /**
     * If a language of the font is the given one, or a more general one like "sr" for "sr-Latn".
     */
    private boolean isLanguage(int index, String language) {
        if (this.languages == null || index < 0 || index >= this.languages.i32(8)) {
            return false;
        }
        int start = this.languages.u16(12 + index * 4);
        int length = this.languages.u16(14 + index * 4);
        if (length == 0 || length > language.length() || length < language.length() && language.charAt(length) != '-') {
            return false;
        }
        for (int i = 0; i < length; i++) {
            if (Character.toLowerCase(language.charAt(i)) != Character.toLowerCase(this.languages.u8(start + i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Changes the glyphs of a text. The ones that disappear stay in the buffer as {@link GlyphBuffer#DELETED_GLYPH}, because they still separate their neighbors.<br><br>
     *
     * <b>{@link #hideDeletedGlyphs(GlyphBuffer, boolean)} always has to be called afterwards</b>, otherwise this number stays in the result, although the font has no such glyph. Between both,
     * {@link de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine#startRun} has to be called.
     *
     * @param flags The result of {@link #getFlags(boolean, boolean, String)}.
     * @param backwards If the glyphs in the buffer go from right to left.
     */
    public void apply(@NotNull GlyphBuffer buffer, int @NotNull [] flags, boolean backwards) {
        SubstitutionMachine machine = this.machine;
        machine.startText(buffer);
        machine.digest.clear();
        for (int i = 0; i < buffer.length; i++) {
            machine.digest.add(buffer.glyphs[i]);
        }
        boolean reversed = false;
        for (int i = 0; i < this.subtables.size(); i++) {
            Subtable subtable = this.subtables.get(i);
            if ((subtable.features & flags[subtable.chain]) == 0 || !subtable.starters.mayShare(machine.digest)) {
                continue;
            }
            if (subtable.states == null) {
                for (int j = 0; j < buffer.length; j++) {
                    int glyph = subtable.replacements.get(buffer.glyphs[j], -1);
                    if (glyph >= 0) {
                        machine.setGlyph(j, glyph);
                    }
                }
                continue;
            }
            boolean startsAtEnd = (subtable.coverage & BACKWARDS) != 0;
            if (((subtable.coverage & LOGICAL) == 0 && backwards != startsAtEnd || (subtable.coverage & LOGICAL) != 0 && startsAtEnd) != reversed) {
                // Turning the text around is easier than going through it backwards, because glyphs get added and moved
                buffer.reverse(0, buffer.length);
                reversed = !reversed;
            }
            machine.run(subtable.coverage & 0xFF, subtable.states);
        }
        if (reversed) {
            buffer.reverse(0, buffer.length);
        }
    }

    /**
     * Gets rid of the glyphs that {@link #apply(GlyphBuffer, int[], boolean)} deleted. Has to be called after {@link de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine#startRun},
     * because that method can need the characters of all glyphs, and this one replaces some of them.
     *
     * @param remove If they have to disappear right now, because <code>GPOS</code> must not see them. Otherwise, they stay as an invisible character until the end, because they still separate their
     * neighbors in the tables of Apple.
     */
    public static void hideDeletedGlyphs(@NotNull GlyphBuffer buffer, boolean remove) {
        if (remove) {
            buffer.startOutput();
            while (buffer.index < buffer.length) {
                if (buffer.glyphs[buffer.index] == GlyphBuffer.DELETED_GLYPH) {
                    buffer.delete();
                } else {
                    buffer.next();
                }
            }
            buffer.finishOutput();
            return;
        }
        for (int i = 0; i < buffer.length; i++) {
            if (buffer.glyphs[i] == GlyphBuffer.DELETED_GLYPH) {
                buffer.setCharacter(i, WORD_JOINER);
            }
        }
    }

}
