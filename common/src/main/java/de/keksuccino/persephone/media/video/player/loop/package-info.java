/**
 * Plays videos that loop without a decoder, from the second loop on. Only for the video player, everything in here can change at any time.<br><br>
 *
 * Decoding the same pictures again and again is a waste. While a loop gets decoded, {@link de.keksuccino.persephone.media.video.player.loop.LoopRecorder} stores what changes from each picture to the next one in
 * a {@link de.keksuccino.persephone.media.video.player.loop.LoopRecording}. If the whole loop fits into the memory that {@link de.keksuccino.persephone.media.video.player.loop.LoopMemory} allows, the decoder can get
 * closed, and {@link de.keksuccino.persephone.media.video.player.loop.LoopReplay} makes exactly the same pictures from the recording. That needs about a tenth of the time that decoding takes. Videos where
 * nearly everything moves all the time don't fit, except for very short ones. They get decoded in every loop.<br><br>
 *
 * {@link de.keksuccino.persephone.media.video.player.loop.BlockRows} describes how the pixels get stored. Nothing in here is thread-safe, except for the memory budget that all videos share.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.player.loop;

import org.jetbrains.annotations.ApiStatus;
