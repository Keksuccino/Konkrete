/**
 * Runs the instructions of TrueType fonts. They exist to fit glyphs to the pixels of small text, which nobody needs here. But a few old fonts for East Asian languages use them to put the strokes of their characters together, so
 * without them, their characters are broken. The numbers of this package are lengths in 1/64 pixels (called F26Dot6 in the specification), if nothing else is written there.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.font.hinting;

import org.jetbrains.annotations.ApiStatus;
