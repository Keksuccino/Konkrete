/**
 * The tables of OpenType fonts that replace and move glyphs: <code>GSUB</code>, <code>GPOS</code>, <code>GDEF</code> and <code>kern</code>. Only for the shaper, everything in here can change at any time.<br><br>
 *
 * The specification is at <code>https://learn.microsoft.com/typography/opentype/spec</code>. A font has features for every script and language, for example <code>liga</code> for ligatures. A feature is a list of
 * lookups. A lookup has a type, for example "replaces several glyphs with one", and a list of subtables with the glyphs it's for.
 * <ul>
 *     <li>{@link LayoutTable} reads the lists of scripts, features and lookups. {@link FeatureMap} picks the lookups for a run out of them and knows their order.</li>
 *     <li>{@link LookupEngine} applies a lookup to all glyphs of a {@link GlyphBuffer}. The single types are in {@link Substitutions} and {@link Positionings}, and {@link Contexts} has the ones that call other
 *     lookups.</li>
 *     <li>{@link GlyphMatcher} decides which glyphs a lookup gets to see.</li>
 *     <li>Glyphs that belong to other ones, like marks on letters, remember them until everything is done, see {@link Attachments}.</li>
 * </ul>
 *
 * Fonts can be damaged, or be made to cause trouble. Reading behind the end of a table gives 0, and there are limits for everything that a font can repeat.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.shape.opentype;

import org.jetbrains.annotations.ApiStatus;
