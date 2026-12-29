package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.aat.AppleKerning;
import de.keksuccino.persephone.media.subtitle.shape.aat.Metamorphosis;
import de.keksuccino.persephone.media.subtitle.shape.aat.Tracking;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphDefinitions;
import de.keksuccino.persephone.media.subtitle.shape.opentype.KerningTable;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LayoutTable;
import java.util.ArrayList;
import java.util.List;

/**
 * The tables of a font that shaping needs, and the plans for everything that already got shaped with it. Not thread-safe.
 */
final class ShapingFont {

    final OpenTypeFont font;
    /** The <code>GDEF</code> table. Never null, it's empty if the font doesn't have it. */
    final GlyphDefinitions definitions;
    /** The <code>GSUB</code> table. Null if the font doesn't have it, or if its version is unknown. */
    final LayoutTable substitutions;
    /** The <code>GPOS</code> table. Null if the font doesn't have it, or if its version is unknown. */
    final LayoutTable positions;
    /** The pairs of the <code>kern</code> table. Null if the font doesn't have the table. */
    final KerningTable kerning;
    /** The <code>morx</code> table of Apple. Null if the font doesn't have it, or if its version is unknown. */
    final Metamorphosis metamorphosis;
    /** The <code>kerx</code> table of Apple. Null if the font doesn't have it, or if its version is unknown. */
    final AppleKerning extendedKerning;
    /** The part of the <code>kern</code> table that isn't pairs, but state tables of Apple. Null if there is none. */
    final AppleKerning stateKerning;
    /** What gets added to the advance of every letter. */
    final int tracking;
    /** The glyph for invisible characters, or 0 if there is none. */
    final int spaceGlyph;
    /** There are only a few combinations of script, language and options, so searching in a list is the fastest. */
    private final List<ShapePlan> plans = new ArrayList<>();

    ShapingFont(OpenTypeFont font) {
        this.font = font;
        FontTable gsub = font.getTable("GSUB");
        FontTable gpos = font.getTable("GPOS");
        this.definitions = new GlyphDefinitions(font.getTable("GDEF"), gsub, gpos);
        this.substitutions = readLayout(gsub, false);
        this.positions = readLayout(gpos, true);
        FontTable kern = font.getTable("kern");
        this.kerning = (kern == null) ? null : new KerningTable(kern);
        this.stateKerning = AppleKerning.ofKern(kern);
        this.metamorphosis = Metamorphosis.of(font.getTable("morx"), font.getTable("feat"), font.getTable("ltag"));
        this.extendedKerning = AppleKerning.ofKerx(font.getTable("kerx"), font.getTable("ankr"));
        // Only newer fonts are made for having it on all the time. They are the ones with a STAT table
        FontTable trak = (font.getTable("STAT") == null) ? null : font.getTable("trak");
        this.tracking = (trak == null) ? 0 : font.scale(Tracking.read(trak));
        this.spaceGlyph = font.getGlyph(' ');
    }

    private static LayoutTable readLayout(FontTable table, boolean positioning) {
        LayoutTable layout = (table == null) ? null : new LayoutTable(table, positioning);
        return (layout == null || !layout.isValid()) ? null : layout;
    }

    ShapePlan getPlan(Character.UnicodeScript script, String language, int options) {
        for (int i = 0; i < this.plans.size(); i++) {
            ShapePlan plan = this.plans.get(i);
            if (plan.matches(script, language, options)) {
                return plan;
            }
        }
        ShapePlan plan = new ShapePlan(this, script, language, options);
        this.plans.add(plan);
        return plan;
    }

}
