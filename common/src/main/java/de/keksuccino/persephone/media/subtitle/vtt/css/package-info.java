/**
 * Reads the style sheets of WebVTT files (section 8 of the specification) and applies them. That's a small part of CSS: only {@code ::cue}, {@code ::cue(...)}, {@code ::cue-region} and {@code ::cue-region(...)} count, and only the properties that the
 * specification allows for them, which are the ones of {@link de.keksuccino.persephone.media.subtitle.vtt.css.StyleProperty}.
 * <ol>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.css.CssTokenizer} splits the text into tokens.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.css.StyleSheetParser} makes a {@link de.keksuccino.persephone.media.subtitle.vtt.css.StyleRule} out of every rule, with the selectors as
 *     {@link de.keksuccino.persephone.media.subtitle.vtt.css.NodeMatcher}s and the declarations as {@link de.keksuccino.persephone.media.subtitle.vtt.css.StyleChange}s. Everything that it doesn't know gets left out.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.css.StyleResolver} applies the rules to the elements of a cue. The result is a {@link de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle} for each of them.</li>
 * </ol>
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.vtt.css;

import org.jetbrains.annotations.ApiStatus;
