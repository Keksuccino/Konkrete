/**
 * Reads WebVTT files and the packets of WebVTT tracks. {@link de.keksuccino.persephone.media.subtitle.vtt.file.VttFile} is the start of everything. The specification defines for every broken file what has to come out of it, and all browsers agree
 * on that. So the parsers here follow its algorithms step by step, also where they look strange.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.ApiStatus;
