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
 * The steps of shaping that depend on the script. This class itself is for all scripts that don't need anything special, like Latin, Cyrillic, Greek and Japanese. Every font and script has its own object.
 */
public class ScriptShaper {

    /** What happens to the advances of marks, which normally don't move the next letter away. */
    public enum MarkAdvances {

        KEEP,
        /** Removes them before <code>GPOS</code>, so that a font can still give a width to a mark. */
        CLEAR_BEFORE_POSITIONING,
        CLEAR_AFTER_POSITIONING

    }

    /** How characters with marks get mapped to glyphs. */
    public enum CompositionMode {

        /** Characters stay as they are. */
        NONE,
        /** Takes the characters of the text if the font has them, and composes everything that isn't a single character. */
        COMPOSED,
        /** The same, but takes characters apart even if the font has them, because the shaper has to see the single parts. */
        DECOMPOSED_FIRST

    }

    /** ISO 15924 codes of the complex scripts without rules of their own. Not all of them are constants in every supported version of Java. */
    private static final String UNIVERSAL = "ahom bali batk berf bhks brah bugi buhd cakm cham cpmn diak dogr dupl gong gonm gran gukh hano hmng hmnp java jurc kali kawi khoj kits krai kthi lana lepc limb mahj maka marc medf modi mtei mult nagm nand newa onao pcun plrd rjng saur seal shrd sidd sind sinh soyo sund sunu sylo tagb takr tale tavt tayo tfng tglg tibt tirh tnsa todr tols toto tutg vith wcho zanb";
    /** The same for scripts with letters that are joined like Arabic ones. */
    private static final String UNIVERSAL_JOINED = "adlm chrs elym gara khar mand mani mong nkoo ougr phag phlp rohg sidt sogd sogo yezi";

    /**
     * @param gsubScript The tag of the script that the font uses for its substitutions, or 0.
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
            case DEVANAGARI, BENGALI, GURMUKHI, GUJARATI, ORIYA, TAMIL, TELUGU, KANNADA, MALAYALAM -> usesDefaultRules(gsubScript) ? new ScriptShaper() : new IndicShaper(script, (gsubScript & 0xFF) != '2');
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
     * @return See {@link Compositions#decompose(int)}.
     */
    public long decompose(@NotNull Compositions compositions, int codepoint) {
        return compositions.decompose(codepoint);
    }

    /**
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
     * Decides which glyphs get which features. The characters are still known, and the glyphs already, too.
     */
    public void setMasks(@NotNull GlyphBuffer buffer) {
    }

    /**
     * Gets called after the substitutions of every stage.
     */
    public void finishStage(int stage, @NotNull GlyphBuffer buffer, @NotNull LookupEngine engine) {
    }

    /**
     * Changes the glyphs after everything else, when they have positions already.
     */
    public void finish(@NotNull GlyphBuffer buffer, @NotNull OpenTypeFont font) {
    }

}
