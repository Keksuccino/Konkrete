/**
 * The tables of Apple's fonts that replace and move glyphs. Many fonts of macOS only have these and not the ones of OpenType. <code>ShapePlan</code> decides which ones get used. Only for the shaper,
 * everything in here can change at any time.
 * <ul>
 *     <li><code>morx</code> replaces glyphs, like <code>GSUB</code> in other fonts. {@link Metamorphosis} reads it, and {@link SubstitutionMachine} does the work of its state tables.</li>
 *     <li><code>kerx</code> moves glyphs, like <code>GPOS</code> in other fonts. {@link AppleKerning} reads it, and {@link KerningMachine} does the work of its state tables. Both also do that for the
 *     state tables in Apple's version of <code>kern</code>.</li>
 *     <li><code>ankr</code> has the points on glyphs at which <code>kerx</code> attaches marks to letters, see {@link AnchorPoints}.</li>
 *     <li><code>trak</code> has the space between all letters, see {@link Tracking}.</li>
 * </ul>
 *
 * The names are the ones of the TrueType Reference Manual. Some of them mean something else than in the package <code>opentype</code>:
 * <ul>
 *     <li><b>State table:</b> rules for sequences of glyphs. The font puts its glyphs into groups, which are called classes. {@link StateMachine} goes through the text and is always in one of several
 *     states. For every state and class, the {@link StateTable} has an entry that tells what to do and what the next state is.</li>
 *     <li><b>Lookup table:</b> gives single glyphs a number, for example their class or the glyph that replaces them, see {@link LookupTable}. It has nothing to do with the lookups of OpenType.</li>
 *     <li><b>Coverage:</b> flags of a subtable, which tell for what kind of text it is and in which direction it goes through the glyphs. In OpenType, it's a list of glyphs.</li>
 *     <li><b>Cross-stream:</b> moves glyphs across the line, so up and down, instead of along it.</li>
 * </ul>
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.shape.aat;

import org.jetbrains.annotations.ApiStatus;
