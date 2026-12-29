/**
 * What is special about shaping text of single scripts. Only for the shaper, everything in here can change at any time.<br><br>
 *
 * {@link ScriptShaper#create(Character.UnicodeScript, int)} chooses the shaper. The class itself is the one for scripts without special rules. All others override the steps where their script is
 * different:
 * <ul>
 *     <li>{@link ArabicShaper}, {@link HebrewShaper}, {@link ThaiShaper} and {@link HangulShaper} choose forms of letters, or change characters before they get mapped to glyphs.</li>
 *     <li>The subclasses of {@link SyllabicShaper} are mostly for the scripts of India and Southeast Asia. They find the syllables of the text with a {@link SyllableGrammar} and change the order of the
 *     glyphs in them. {@link UniversalShaper} is for all complex scripts that have no shaper of their own, also from other places, like Mongolian.</li>
 * </ul>
 *
 * Microsoft describes the rules at <code>https://learn.microsoft.com/typography/script-development</code>. They are clear about the order of the steps and the features, but not about every
 * detail.<br><br>
 *
 * The words for the parts of a syllable, which the classes for India and Southeast Asia use everywhere:
 * <ul>
 *     <li><b>Base:</b> the main consonant of a syllable. Everything else stands around it.</li>
 *     <li><b>Virama</b> or <b>halant:</b> two words for the same sign. A consonant without a vowel sign still has a vowel, which isn't written. A virama removes it, and often connects the consonant
 *     with the next one. Then, the font draws both together, and the sign itself isn't visible.</li>
 *     <li><b>Stacker:</b> a virama that is only there for connecting two consonants, and never visible itself.</li>
 *     <li><b>Matra:</b> a vowel sign that belongs to a consonant. It can stand on every side of it, also in front of it, although it always comes after it in the text.</li>
 *     <li><b>Reph</b> or <b>repha:</b> the letter ra at the start of a syllable, in the form of a small sign that stands on top of a consonant behind it. So its glyph has to move behind the
 *     base.</li>
 *     <li><b>Half form:</b> the narrow form of a consonant in front of the base.</li>
 *     <li><b>Subjoined</b> or <b>below-base:</b> a consonant in a small form below the base. <b>Post-base</b> ones stand behind the base, and <b>pre-base</b> ones in front of it, although they come
 *     after it in the text.</li>
 *     <li><b>Medial consonant:</b> a consonant that is a sign between the other consonants and the vowel signs.</li>
 *     <li><b>Nukta:</b> a dot at a consonant that makes another sound out of it.</li>
 *     <li><b>Anusvara</b> and <b>visarga:</b> signs for sounds at the end of a syllable.</li>
 *     <li><b>Joiner</b> and <b>non-joiner:</b> invisible characters behind a virama, with which the text asks for a half form or for a virama that stays visible.</li>
 * </ul>
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.shape.script;

import org.jetbrains.annotations.ApiStatus;
