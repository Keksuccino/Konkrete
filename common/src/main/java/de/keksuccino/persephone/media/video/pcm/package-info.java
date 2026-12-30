/**
 * PCM, which is sound without any compression: just one number after the other. {@link de.keksuccino.persephone.media.video.AudioDecoders} creates the {@link PcmDecoder}.<br><br>
 *
 * There is nothing to decode, but there are a lot of ways to write down a number: with 8 to 64 bits, as an integer or a float, with or without a sign, and with the lowest or the highest byte first.
 * Every container has its own way to tell which one it is. They all turn it into a {@link PcmFormat}, so the decoder doesn't need to know about them.<br><br>
 *
 * <b>PCM has no packets of its own.</b> A file can have one packet for every moment of the sound, or one for several seconds. Containers combine or split them, so that no packet has more than
 * {@link PcmFormat#MAX_SAMPLES_PER_PACKET} samples per channel.
 */
package de.keksuccino.persephone.media.video.pcm;
