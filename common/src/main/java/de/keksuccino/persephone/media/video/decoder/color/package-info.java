/**
 * The math behind the colors of videos: from the YUV pixels of any video to RGB pixels for a normal screen (sRGB or BT.709). {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#toArgb()} does it on
 * the CPU, and the video player does the same in the shader {@code video.fsh}, with numbers that come from here. Both have to give the same colors, so <b>never change a formula in only one of them</b>.<br><br>
 *
 * Videos with the colors of normal screens only need one matrix, see {@link de.keksuccino.persephone.media.video.decoder.YuvMatrix}. HDR videos and videos with more colors than a normal screen can show also need
 * {@link de.keksuccino.persephone.media.video.decoder.color.LightMapping}.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.decoder.color;

import org.jetbrains.annotations.ApiStatus;
