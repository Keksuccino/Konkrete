package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.audio.Speaker;
import de.keksuccino.persephone.media.video.flac.FlacSample;
import de.keksuccino.persephone.media.video.mp3.Mp3Sample;
import de.keksuccino.persephone.media.video.pcm.PcmFormat;
import de.keksuccino.persephone.media.video.pcm.PcmFormat.Encoding;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * What containers find out about packets without decoding them. The tests of Vorbis are in the ones of the containers.
 */
class AudioPacketLengthsTest {

    @Test
    void countsTheSamplesOfAllCodecs() {
        check(AudioCodec.FLAC, FlacSample.codecPrivate(16), 0, FlacSample.SAMPLE_RATE, FlacSample.packets(16), FlacSample.LENGTHS);
        List<byte[]> mp3 = Mp3Sample.MPEG1.packets();
        check(AudioCodec.MP3, new byte[0], Mp3Sample.MPEG1.sampleRate, Mp3Sample.MPEG1.sampleRate, mp3, mp3.stream().mapToInt(packet -> 1152).toArray());
        check(AudioCodec.AC3, new byte[0], 48000, 48000, List.of(AudioFrames.ac3(8, true), AudioFrames.ac3(8, false)), 1536, 1536);
        check(AudioCodec.EAC3, new byte[0], 48000, 48000, List.of(AudioFrames.eac3(0, 0, 0, 2, false), AudioFrames.surround71(), AudioFrames.ac3(8, false)), 256, 1536, 1536);
        // 20 and 2.5 milliseconds, always with 48000 Hz, no matter what the file says
        check(AudioCodec.OPUS, new byte[0], 44100, 48000, List.of(new byte[]{(byte) 0xF8, 1}, new byte[]{(byte) 0xE0, 1}), 960, 120);
        byte[] pcm = PcmFormat.ofIntegers(Encoding.SIGNED, true, 3, 96000, Speaker.getDefaults(6)).toCodecPrivate();
        check(AudioCodec.PCM, pcm, 0, 96000, List.of(new byte[180], new byte[17]), 10, 0);
    }

    private static void check(AudioCodec codec, byte[] codecPrivate, int trackRate, int sampleRate, List<byte[]> packets, int... samples) {
        AudioPacketLengths lengths = create(codec, codecPrivate, trackRate);
        assertEquals(sampleRate, lengths.getSampleRate());
        lengths.moveTo(false);
        // Only the packets of Vorbis need the one before
        assertFalse(lengths.isPreviousMissing());
        assertArrayEquals(samples, packets.stream().mapToInt(packet -> {
            byte[] data = new byte[packet.length + 5];
            System.arraycopy(packet, 0, data, 3, packet.length);
            return lengths.next(data, 3, packet.length);
        }).toArray(), codec::toString);
    }

    @Test
    void brokenHeadersGiveNoSampleRate() {
        for (AudioCodec codec : List.of(AudioCodec.VORBIS, AudioCodec.FLAC, AudioCodec.PCM)) assertEquals(0, create(codec, new byte[]{1, 2, 3}, 48000).getSampleRate());
    }

    private static AudioPacketLengths create(AudioCodec codec, byte[] codecPrivate, int sampleRate) {
        return new AudioPacketLengths(new AudioTrackInfo(new TrackInfo(1L, TrackType.AUDIO, "Test", null, null, Set.of(), null), codec, codecPrivate, sampleRate, 2, 0L, 0L));
    }

    @Test
    void readsTheFormatFromTheStartOfAPacket() {
        assertFormat(new AudioFormat(44100, 2), AudioCodec.MP3, AudioFrames.mpeg(AudioFrames.MP3_STEREO, 1));
        assertFormat(new AudioFormat(48000, 6), AudioCodec.AC3, AudioFrames.ac3(8, true));
        assertFormat(new AudioFormat(48000, 2), AudioCodec.EAC3, AudioFrames.eac3(0, 0, 3, 2, false));
        assertFormat(new AudioFormat(48000, 8), AudioCodec.EAC3, AudioFrames.surround71());
        // The decoder can play both, so the name in the file doesn't matter
        assertFormat(new AudioFormat(48000, 6), AudioCodec.AC3, AudioFrames.eac3(0, 0, 3, 7, true));
        assertFormat(new AudioFormat(48000, 6), AudioCodec.EAC3, AudioFrames.ac3(8, true));
        assertNull(AudioFormat.read(AudioCodec.MP3, new byte[20], 0, 20));
        assertNull(AudioFormat.read(AudioCodec.AC3, new byte[20], 0, 20));
        assertNull(AudioFormat.read(AudioCodec.AC3, new byte[]{0x0B, 0x77}, 0, 2));
        assertNotNull(AudioFormat.findOtherCodec(AudioCodec.AC3, AudioFrames.ac3(9, true), 0, 256));
        assertNotNull(AudioFormat.findOtherCodec(AudioCodec.EAC3, AudioFrames.ac3(17, true), 0, 256));
        assertEquals("MP2", AudioFormat.findOtherCodec(AudioCodec.MP3, AudioFrames.mpeg(AudioFrames.MP2, 1), 0, 417));
    }

    private static void assertFormat(AudioFormat expected, AudioCodec codec, byte[] packet) {
        assertEquals(expected, AudioFormat.read(codec, Arrays.copyOf(packet, AudioFormat.getNeededSize(codec, packet.length)), 0, packet.length));
        assertNull(AudioFormat.findOtherCodec(codec, packet, 0, packet.length));
    }

}
