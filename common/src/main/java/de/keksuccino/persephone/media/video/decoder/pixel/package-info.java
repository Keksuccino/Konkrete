/**
 * Calculations with several pixels at once that more than one codec needs. Only for the decoders, everything in here can change at any time.<br><br>
 *
 * Nothing in here checks its parameters, because that would cost too much time for every single block. A block with a size that a method doesn't allow causes no exception, but wrong pixels in the
 * block or next to it.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.ApiStatus;
