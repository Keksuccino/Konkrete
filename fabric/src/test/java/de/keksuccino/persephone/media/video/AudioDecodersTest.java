package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.audio.Speaker;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.flac.FlacSample;
import de.keksuccino.persephone.media.video.pcm.PcmFormat;
import de.keksuccino.persephone.media.video.vorbis.VorbisSample;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AudioDecodersTest {

    /**
     * The demuxers use them for pauses, see {@link de.keksuccino.persephone.media.video.container.Demuxer#readPacket()}.
     */
    @ParameterizedTest
    @EnumSource
    void emptyPacketsHaveNoSound(AudioCodec codec) throws VideoFormatException {
        byte[] codecPrivate = switch (codec) {
            case VORBIS -> VorbisSample.codecPrivate();
            case FLAC -> FlacSample.codecPrivate(16);
            case PCM -> PcmFormat.ofFloats(false, 4, 48000, Speaker.getDefaults(2)).toCodecPrivate();
            case OPUS, MP3, AC3, EAC3 -> new byte[0];
        };
        TrackInfo track = new TrackInfo(1L, TrackType.AUDIO, codec.getDisplayName(), null, null, Set.of(), null);
        AudioDecoder decoder = AudioDecoders.create(new AudioTrackInfo(track, codec, codecPrivate, 48000.0D, 2, 0L, 0L));
        for (int i = 0; i < 2; i++) assertEquals(0, decoder.decode(new byte[0], 0, 0, new short[0], 0));
    }

    /**
     * Nothing else knows their format, because they have no setup data.
     */
    @ParameterizedTest
    @EnumSource(names = {"MP3", "AC3", "EAC3"})
    void codecsWithoutSetupUseTheFormatOfTheTrack(AudioCodec codec) throws VideoFormatException {
        for (int channels = 1; channels <= 2; channels++) {
            AudioDecoder decoder = AudioDecoders.create(new AudioTrackInfo(new TrackInfo(1L, TrackType.AUDIO, codec.getDisplayName(), null, null, Set.of(), null), codec, new byte[0], 32000.0D, channels, 0L, 0L));
            assertEquals(32000, decoder.getSampleRate());
            assertEquals(channels, decoder.getChannels());
        }
    }

}
