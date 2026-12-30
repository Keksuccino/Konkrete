package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LayoutTable;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.opentype.OpenTypeTags;
import de.keksuccino.persephone.media.subtitle.shape.unicode.Compositions;
import org.jetbrains.annotations.NotNull;

/**
 * The steps of shaping that depend on the script. This class itself is for all scripts that don't need anything special, like Latin, Cyrillic, Greek and Japanese. Every combination of font, script,
 * language and options has its own object, which gets used for all of its texts. The methods get called in this order:
 * <ol>
 *     <li>Once at the start: {@link #collectFeatures(FeatureMap.Builder)}, {@link #overrideFeatures(FeatureMap.Builder)} and {@link #initialize(FeatureMap, OpenTypeFont)}.</li>
 *     <li>For every text, first {@link #prepareText(GlyphBuffer)}. While the characters get mapped to glyphs, {@link #decompose(Compositions, int)}, then {@link #reorderMarks(GlyphBuffer, int, int)},
 *     then {@link #compose(Compositions, int, int)}.</li>
 *     <li>{@link #setMasks(GlyphBuffer)}, which is the last step that can look at the characters.</li>
 *     <li>{@link #finishStage(int, GlyphBuffer, LookupEngine)} after every stage of substitutions.</li>
 *     <li>{@link #finish(GlyphBuffer, OpenTypeFont)}, when the glyphs have their positions.</li>
 * </ol>
 *
 * Fonts with a <code>morx</code> table don't need the steps of the subclasses, because that table does all of this itself.
 */
public class ScriptShaper {

    /** What happens to the advances of marks, which normally don't move the next letter away. */
    public enum MarkAdvances {

        /** Marks keep the advances of the font. */
        KEEP,
        /** Removes them before <code>GPOS</code>, so that a font can still give a width to a mark. */
        CLEAR_BEFORE_POSITIONING,
        /** Removes them after all positions of the font, so marks never have a width. */
        CLEAR_AFTER_POSITIONING

    }

    /**
     * What happens to characters with marks when they get mapped to glyphs. In all modes, characters that the font doesn't have get taken apart if it has the parts, and marks behind a letter get
     * sorted.
     */
    public enum CompositionMode {

        /** Characters stay as they are if the font has them, also with marks behind them. Nothing gets combined. */
        NONE,
        /**
         * Characters without marks behind them stay as they are if the font has them. A character with marks behind it gets taken apart, and then everything gets combined again as far as the font has
         * glyphs for it.
         */
        COMPOSED,
        /**
         * All characters get taken apart, even if the font has them, because the shaper has to see the single parts. Then they get combined again, as far as the font has glyphs for it and
         * {@link ScriptShaper#compose(Compositions, int, int)} allows it.
         */
        DECOMPOSED_FIRST

    }

    /** ISO 15924 codes of the complex scripts without rules of their own. Not all of them are constants in every supported version of Java. */
    private static final String UNIVERSAL = "ahom bali batk berf bhks brah bugi buhd cakm cham cpmn diak dogr dupl gong gonm gran gukh hano hmng hmnp java jurc kali kawi khoj kits krai kthi lana lepc limb mahj maka marc medf modi mtei mult nagm nand newa onao pcun plrd rjng saur seal shrd sidd sind sinh soyo sund sunu sylo tagb takr tale tavt tayo tfng tglg tibt tirh tnsa todr tols toto tutg vith wcho zanb";
    /** The same for scripts with letters that are joined like Arabic ones. */
    private static final String UNIVERSAL_JOINED = "adlm chrs elym gara khar mand mani mong nkoo ougr phag phlp rohg sidt sogd sogo yezi";

    /**
     * Makes the shaper for a script. Most scripts only get their special rules if the font knows the script, otherwise the changed order of the glyphs would make the text wrong.
     *
     * @param gsubScript The result of {@link FeatureMap.Builder#getSubstitutionScript()}: the tag of the script that the font uses for its substitutions, or 0.
     */
    @NotNull
    public static ScriptShaper create(@NotNull Character.UnicodeScript script, int gsubScript) {
        return switch (script) {
            // Works without help of the font for Arabic, but not for Syriac
            case ARABIC -> new ArabicShaper(true);
            case SYRIAC -> (gsubScript == LayoutTable.DEFAULT_SCRIPT) ? new ScriptShaper() : new ArabicShaper(false);
            case HEBREW -> new HebrewShaper();
            case THAI, LAO -> new ThaiShaper(script == Character.UnicodeScript.THAI && gsubScript != OpenTypeTags.of("thai"));
            case HANGUL -> new HangulShaper();
            case KHMER -> new KhmerShaper();
            // The tag "mymr" is for old fonts that work without a special shaper
            case MYANMAR -> (usesDefaultRules(gsubScript) || gsubScript == OpenTypeTags.of("mymr")) ? new ScriptShaper() : new MyanmarShaper();
            // The number at the end of the tag is the version of the rules that the font was made for: none for the first, 2 for the second, and 3 for the rules that all newer scripts have too
            case DEVANAGARI, BENGALI, GURMUKHI, GUJARATI, ORIYA, TAMIL, TELUGU, KANNADA, MALAYALAM -> {
                if (usesDefaultRules(gsubScript)) yield new ScriptShaper();
                int version = gsubScript & 0xFF;
                yield (version == '3') ? new UniversalShaper(false) : new IndicShaper(script, version != '2');
            }
            default -> {
                boolean joined = UNIVERSAL_JOINED.contains(OpenTypeTags.getCode(script));
                yield ((joined || UNIVERSAL.contains(OpenTypeTags.getCode(script))) && !usesDefaultRules(gsubScript)) ? new UniversalShaper(joined) : new ScriptShaper();
            }
        };
    }

    /**
     * Fonts that don't know a script only have what's in their lookups for all scripts. The reordering of the special shapers would make it wrong.
     */
    private static boolean usesDefaultRules(int gsubScript) {
        return gsubScript == LayoutTable.DEFAULT_SCRIPT || gsubScript == OpenTypeTags.of("latn");
    }

    /**
     * Adds the features that the script needs, before the ones that are on for all scripts.
     */
    public void collectFeatures(@NotNull FeatureMap.Builder builder) {
    }

    /**
     * Changes features after all others, including the ones that the caller wants.
     */
    public void overrideFeatures(@NotNull FeatureMap.Builder builder) {
    }

    /**
     * Gets called once, when it's clear what the font has.
     */
    public void initialize(@NotNull FeatureMap features, @NotNull OpenTypeFont font) {
    }

    @NotNull
    public MarkAdvances getMarkAdvances() {
        return MarkAdvances.CLEAR_AFTER_POSITIONING;
    }

    @NotNull
    public CompositionMode getCompositionMode() {
        return CompositionMode.COMPOSED;
    }

    /**
     * If the shaper does something itself when the font has no <code>GPOS</code> table: it places marks with the help of the shapes of the glyphs, and takes distances out of the <code>kern</code> table.
     */
    public boolean hasFallbackPositions() {
        return true;
    }

    /**
     * The script that <code>GPOS</code> must have, or 0. Without it, the positions of the font don't get used.
     */
    public int getRequiredPositionScript() {
        return 0;
    }

    /**
     * Changes the characters before they get mapped to glyphs.
     */
    public void prepareText(@NotNull GlyphBuffer buffer) {
    }

    /**
     * Takes a character apart into a letter and a mark. Shapers can change this for characters that fonts want to have in another way.
     *
     * @return See {@link Compositions#decompose(int)}.
     */
    public long decompose(@NotNull Compositions compositions, int codepoint) {
        return compositions.decompose(codepoint);
    }

    /**
     * Combines a letter and a mark. Shapers can change this for characters that fonts want to have in another way.
     *
     * @return See {@link Compositions#compose(int, int)}.
     */
    public int compose(@NotNull Compositions compositions, int first, int second) {
        return compositions.compose(first, second);
    }

    /**
     * Changes the order of the marks behind a letter, which already are sorted by their combining classes.
     */
    public void reorderMarks(@NotNull GlyphBuffer buffer, int start, int end) {
    }

    /**
     * Switches features on for single glyphs, by adding the bits of {@link FeatureMap#getMask(String)} to {@link GlyphBuffer#masks}. Never replace the masks, because they already have the features
     * that are on for all glyphs.<br><br>
     *
     * All characters have their glyphs here. It's the last step where {@link GlyphBuffer#codepoints} is valid, so everything that later steps need to know about the characters has to be stored now,
     * see {@link GlyphBuffer#setScriptData(int, int)}.
     */
    public void setMasks(@NotNull GlyphBuffer buffer) {
    }

    /**
     * Gets called after the substitutions of every stage, for example to change the order of the glyphs.
     *
     * @param stage The number that {@link FeatureMap.Builder#endStage()} returned for the stage when the features got collected.
     */
    public void finishStage(int stage, @NotNull GlyphBuffer buffer, @NotNull LookupEngine engine) {
    }

    /**
     * Changes the glyphs after everything else, when they have positions already.
     */
    public void finish(@NotNull GlyphBuffer buffer, @NotNull OpenTypeFont font) {
    }

}
