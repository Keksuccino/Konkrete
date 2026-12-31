package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.ac3.Ac3Decoder;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.flac.FlacDecoder;
import de.keksuccino.persephone.media.video.mp3.Mp3Decoder;
import de.keksuccino.persephone.media.video.opus.OpusDecoder;
import de.keksuccino.persephone.media.video.pcm.PcmDecoder;
import de.keksuccino.persephone.media.video.vorbis.VorbisDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the decoder that turns the packets of an audio track into 16-bit samples. Only for code that needs the samples themselves, because
 * {@link de.keksuccino.persephone.media.video.player.VideoPlayer} already plays the sound of a video.
 * <pre>{@code
 * try (Demuxer demuxer = Demuxers.open(source)) {
 *     AudioTrackInfo track = demuxer.getAudioTrack();
 *     if (track == null) return; // No sound, or none that is supported
 *     demuxer.selectTracks(track.track());
 *     AudioDecoder decoder = AudioDecoders.create(track);
 *     short[] samples = new short[decoder.getMaxSamplesPerPacket() * decoder.getChannels()];
 *     for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
 *         int count = decoder.decode(packet.data(), packet.offset(), packet.size(), samples, 0);
 *         // The array starts with "count" samples per channel now. Stereo is left, right, left, right...
 *     }
 * }
 * }</pre>
 * Not all of these samples belong to the sound, {@link #create(AudioTrackInfo)} tells which ones have to get cut off.
 */
public final class AudioDecoders {

    private AudioDecoders() {
    }

    /**
     * Creates a new decoder for an audio track. It doesn't have to get closed. Call {@link AudioDecoder#reset()} after every seek. Always use the channels and the sample rate of the decoder,
     * because the ones of the track info can be wrong.<br><br>
     *
     * <b>The decoder also returns samples that don't belong to the sound.</b> They have to get cut off, otherwise there is extra sound or silence at the start and the end, and everything is a
     * bit too late:
     * <ul>
     *     <li>All samples with a negative time. The first sample of a packet has the time {@link de.keksuccino.persephone.media.video.container.Packet#timestampNanos()}.</li>
     *     <li>{@link de.keksuccino.persephone.media.video.container.Packet#discardPaddingNanos()} at the end of a packet, or at its start if the value is negative.</li>
     * </ul>
     *
     * @throws VideoFormatException If the headers of the track are broken or use something that isn't supported.
     */
    @NotNull
    public static AudioDecoder create(@NotNull AudioTrackInfo track) throws VideoFormatException {
        return switch (track.codec()) {
            case VORBIS -> new VorbisDecoder(track.codecPrivate());
            case OPUS -> new OpusDecoder(track.codecPrivate());
            case MP3 -> new Mp3Decoder((int) Math.round(track.sampleRate()), track.channels());
            case FLAC -> new FlacDecoder(track.codecPrivate(), track.channels(), track.sampleRate());
            case PCM -> new PcmDecoder(track.codecPrivate());
            case AC3, EAC3 -> new Ac3Decoder((int) Math.round(track.sampleRate()), track.channels());
        };
    }

}
