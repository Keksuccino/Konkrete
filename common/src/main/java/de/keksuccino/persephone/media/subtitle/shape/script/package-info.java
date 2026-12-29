/**
 * What is special about shaping text of single scripts. Only for the shaper, everything in here can change at any time.<br><br>
 *
 * {@link ScriptShaper#create(Character.UnicodeScript, int)} chooses the shaper. The class itself is the one for scripts without special rules. All others override the steps where their script is different:
 * <ul>
 *     <li>{@link ArabicShaper}, {@link HebrewShaper}, {@link ThaiShaper} and {@link HangulShaper} choose forms of letters, or change characters before they get mapped to glyphs.</li>
 *     <li>The subclasses of {@link SyllabicShaper} are for the scripts of India and Southeast Asia. They find the syllables of the text with a {@link SyllableGrammar} and change the order of the glyphs in them.
 *     {@link UniversalShaper} is for all of these scripts that have no shaper of their own.</li>
 * </ul>
 *
 * Microsoft describes the rules at <code>https://learn.microsoft.com/typography/script-development</code>. They are clear about the order of the steps and the features, but not about every detail.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.shape.script;

import org.jetbrains.annotations.ApiStatus;
