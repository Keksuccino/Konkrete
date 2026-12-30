package de.keksuccino.persephone.media.video.flac;

import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FlacHeadersTest {

    private static final int STREAM_INFO_SIZE = 34;

    private final byte[] streamInfo = new RandomFlacStream(0L, 96000, 6, 24).codecPrivate(4608);

    @Test
    void readsTheStreamInfoInAllForms() {
        byte[] withoutLastFlag = this.streamInfo.clone();
        withoutLastFlag[4] = 0;
        byte[] withoutSignature = Arrays.copyOfRange(this.streamInfo, 4, this.streamInfo.length);
        byte[] onlyContent = Arrays.copyOfRange(this.streamInfo, 8, this.streamInfo.length);
        assertEquals(STREAM_INFO_SIZE, onlyContent.length);
        for (byte[] data : new byte[][] { this.streamInfo, withoutLastFlag, withoutSignature, onlyContent }) {
            FlacHeaders headers = new FlacHeaders(data);
            assertEquals(96000, headers.sampleRate);
            assertEquals(6, headers.channels);
            assertEquals(24, headers.bits);
            assertEquals(4608, headers.maxBlockSize);
            assertEquals(0, headers.channelMask);
        }
    }

    @Test
    void unknownValuesAreZero() {
        for (byte[] data : new byte[][] { new byte[0], new byte[3], new byte[STREAM_INFO_SIZE], new byte[42], Arrays.copyOf(this.streamInfo, 41) }) {
            FlacHeaders headers = new FlacHeaders(data);
            assertEquals(0, headers.sampleRate);
            assertEquals(0, headers.channels);
            assertEquals(0, headers.bits);
            assertEquals(FrameHeader.MAX_BLOCK_SIZE, headers.maxBlockSize);
        }
    }

    @Test
    void readsTheChannelMask() {
        assertEquals(0x60F, this.readMask("ARTIST=x", "WAVEFORMATEXTENSIBLE_CHANNEL_MASK=0x60F"));
        assertEquals(0x12104, this.readMask("waveformatextensible_channel_mask=0X00012104", "TITLE=x"));
        assertEquals(0, this.readMask("WAVEFORMATEXTENSIBLE_CHANNEL_MASK=0x"));
        assertEquals(0, this.readMask("WAVEFORMATEXTENSIBLE_CHANNEL_MASK=0x3G"));
        assertEquals(0, this.readMask("WAVEFORMATEXTENSIBLE_CHANNEL_MASK"));
    }

    @Test
    void brokenLengthsDoNoHarm() {
        byte[] data = withComments(this.streamInfo, "TITLE=x", "WAVEFORMATEXTENSIBLE_CHANNEL_MASK=0x60F", "ARTIST=x");
        for (int size = 0; size < data.length; size++) new FlacHeaders(Arrays.copyOf(data, size));
        Random random = new Random(1L);
        for (int i = 0; i < 2000; i++) {
            byte[] damaged = data.clone();
            for (int changes = random.nextInt(4); changes >= 0; changes--) damaged[random.nextInt(damaged.length)] = (byte) (random.nextBoolean() ? 0xFF : random.nextInt(256));
            new FlacHeaders(damaged);
        }
    }

    private int readMask(String... comments) {
        return new FlacHeaders(withComments(this.streamInfo, comments)).channelMask;
    }

    /**
     * Adds a block with comments behind the stream info, and an empty block in between.
     */
    static byte[] withComments(byte[] streamInfo, String... comments) {
        int size = 8 + 5;
        for (String comment : comments) size += 4 + comment.length();
        ByteBuffer data = ByteBuffer.allocate(streamInfo.length + 4 + 4 + size).put(streamInfo).putInt(0x01000000).putInt(0x84000000 | size);
        data.order(ByteOrder.LITTLE_ENDIAN).putInt(5).put("Maker".getBytes(StandardCharsets.US_ASCII)).putInt(comments.length);
        for (String comment : comments) data.putInt(comment.length()).put(comment.getBytes(StandardCharsets.US_ASCII));
        byte[] result = data.array();
        result[4] = 0;
        return result;
    }

}
