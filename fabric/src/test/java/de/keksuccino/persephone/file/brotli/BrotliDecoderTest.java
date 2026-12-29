package de.keksuccino.persephone.file.brotli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Random;
import java.util.stream.Stream;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * All streams in here come from the encoder of Google.
 */
class BrotliDecoderTest {

    private static final String[] WORDS = {"the", "quick", "brown", "fox", "jumps", "over", "a", "lazy", "dog", ",", "\u00DCberraschung", "f\u00FCr", "\u65E5\u672C\u8A9E", "<div>", "information", "government"};
    /** 60 words, compressed as good as possible, and as fast as possible. The first one uses the dictionary. */
    private static final String BEST = "G4cBAIzUUY3b2dRtqY7+kE19qr9BPFwEtVeLk9dsB+z/2+2um2AE/TAaYGFglm4TpOiXmJt6edoJn8PHqX9cNswMFd4LxP4BLYEyZu44TjgH3zWJ4afKJ7UEiHBzku+H4Mstgqv0PQ3VTbNGPIT6KQPsrq7RXhogZQqSJkHGqWKusBFiJFBhtd/rJiJDAA==";
    private static final String FAST = "i8MAAICqqqrq/3RluOvhaGCnu6iZqLqau4qYiamqL6eLXwz85hcHPxz9Zqe7gVvu2reVarF23/b4gOEL1jmFAebGxI6bjGXPhCRBLVNJKlhqGs4I+89ADW96lZn8mGqeVxC6MbUeURubZJaC4/k+tu//88KtqOG60OPunXeNvh/xTsiSnQg5gBGUF4d982xG63CqEjFqTK+UEYSgt+7i3tZIo/JMJ2pdDRRa4agJEj6IVNEEc8b9KEC4TnBsLlEbm2SWAgc3";
    /** 300 words. Copies can only reach back 1 KB. */
    private static final String SMALL_WINDOW = "oUA7ACDwUbcn3fEFbCJ/d/3/xBFmabSaQvtJ7hZ+hULjMCKTWZ49+tkK1wrlKqvTYonR+PDltoMWuvIVrbdi/6ni/5bPNSzjObz+0Oz9tAolWX2kgjxq6PRNwEvHc/80h4eJfg+XBiIdix3f/7T+N+TLwhqrfSiVjSWnjfiFivFqI9AndpPN1hBiS0hlIgiYhowMSwaOAmxRCVHZvlk+6tgahGAITt4GV4bRCGyez3eZ4pKYxOypeI+O563K/6GKv98oEKJFGDZLFqgsHHiRfrD1TuO1Y8oAm8kHEeOPaDRjFaaTghgVGYy0Twfcs4xNjoj2Co+qv4xHkG8nBhoQsKhayUPYwfNlL0JElgvjGcpJ1uG0t5zE2lOBsZd0ajWYyotJ/Dpe3mAGOqhGavaWIORxicdIF5M0rzGNK8SpL9o19DST9jvXxlqd9FRqdE5l5CO9FK6Rm5/sVVhHxyUQ26wBY+/q7JhEchu5Z1TAztFHMKGaCRIyx8hMLfC6uzcnkSaqgakwtpHejcizjWDwU2olo6lfxntgZEQeNm9gBl+dbveIJN0RVu0m7hb7AQ==";
    /** Bytes that can't get compressed. */
    private static final String NOISE = "ixOAxn6Ba0v74vtU9r3ffBzhhwG/Md5Wcg9HZ2aHWaqIPFnqVhN70oWh2AM=";
    /** Copies overlap with themselves. */
    private static final String ZEROS = "W5+GgX8CIB4LBLL8AgA=";

    private static byte[] words(int count) {
        StringBuilder text = new StringBuilder();
        int[] seed = {1};
        for (int i = 0; i < count; i++) text.append((i == 0) ? "" : " ").append(WORDS[next(seed) % WORDS.length]);
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] noise(int length) {
        byte[] data = new byte[length];
        int[] seed = {1};
        for (int i = 0; i < length; i++) data[i] = (byte) next(seed);
        return data;
    }

    private static int next(int[] seed) {
        seed[0] = (seed[0] * 1103515245 + 12345) & 0x7FFFFFFF;
        return seed[0] >> 16;
    }

    static Stream<Arguments> streams() {
        return Stream.of(Arguments.of("Ow==", new byte[0]), Arguments.of(BEST, words(60)), Arguments.of(FAST, words(60)), Arguments.of(SMALL_WINDOW, words(300)), Arguments.of(NOISE, noise(40)), Arguments.of(ZEROS, new byte[100_000]));
    }

    private static byte[] decode(byte[] stream, int size) throws IOException {
        return BrotliDecoder.decode(new ByteArrayInputStream(stream), size);
    }

    /**
     * It has texts in several languages, numbers and noise, so it changes its prefix codes all the time, and uses all ways to choose them.
     */
    private static byte[] readMixedStream() throws IOException {
        try (InputStream in = BrotliDecoderTest.class.getResourceAsStream("/brotli/mixed.br")) {
            return in.readAllBytes();
        }
    }

    private static long checksum(byte[] data) {
        CRC32 checksum = new CRC32();
        checksum.update(data);
        return checksum.getValue();
    }

    @ParameterizedTest
    @MethodSource("streams")
    void unpacksStreams(String stream, byte[] expected) throws IOException {
        assertArrayEquals(expected, decode(Base64.getDecoder().decode(stream), expected.length));
    }

    @Test
    void readsPiecesOfAnySize() throws IOException {
        byte[] stream = readMixedStream();
        assertEquals(0x1BC575ABL, checksum(decode(stream, 25943)));
        Random random = new Random(1L);
        InputStream slow = new FilterInputStream(new ByteArrayInputStream(stream)) {

            @Override
            public int read(byte[] target, int offset, int length) throws IOException {
                return super.read(target, offset, Math.min(length, 1 + random.nextInt(20)));
            }

        };
        assertEquals(0x1BC575ABL, checksum(BrotliDecoder.decode(slow, 25943)));
    }

    /**
     * The reader gets the stream in pieces of 64 KB, and the end of a piece can be everywhere. These streams have zeros that aren't compressed, a short compressed part, and more zeros. The end of the first piece moves through all of them.
     */
    @Test
    void continuesWithTheNextPieceEverywhere() throws IOException {
        byte[] compressed = HexFormat.of().parseHex("c00000002a4c2c200ae0aaaaaa700c10");
        byte[] text = "ababababababababababababa".getBytes(StandardCharsets.US_ASCII);
        for (int zeros = 65_300; zeros <= 65_536; zeros++) {
            int length = zeros - 1;
            byte[] stream = new byte[4 + zeros + compressed.length + 201];
            stream[0] = 0x0C;
            stream[1] = (byte) ((length & 31) << 3);
            stream[2] = (byte) (length >> 5);
            stream[3] = (byte) (8 + (length >> 13));
            System.arraycopy(compressed, 0, stream, 4 + zeros, compressed.length);
            stream[stream.length - 1] = 3;
            byte[] expected = new byte[zeros + text.length + 200];
            System.arraycopy(text, 0, expected, zeros, text.length);
            assertArrayEquals(expected, decode(stream, expected.length));
        }
    }

    @Test
    void onlyAcceptsTheRightSize() {
        byte[] stream = Base64.getDecoder().decode(BEST);
        int size = words(60).length;
        for (int wrong : new int[] {0, size - 1, size + 1}) assertThrows(IOException.class, () -> decode(stream, wrong));
    }

    @Test
    void noticesMissingData() throws IOException {
        byte[] mixed = readMixedStream();
        for (byte[] stream : new byte[][] {Base64.getDecoder().decode(BEST), Base64.getDecoder().decode(NOISE), Base64.getDecoder().decode(ZEROS)}) {
            for (int length = 0; length < stream.length; length++) {
                byte[] part = Arrays.copyOf(stream, length);
                assertThrows(IOException.class, () -> decode(part, 100_000));
            }
        }
        for (int length = 0; length < mixed.length; length += 101) {
            byte[] part = Arrays.copyOf(mixed, length);
            assertThrows(IOException.class, () -> decode(part, 25943));
        }
    }

    /**
     * Many mistakes only change the result. All others have to end with the right exception, and quickly.
     */
    @Test
    void survivesBrokenData() throws IOException {
        byte[] original = readMixedStream();
        Random random = new Random(1L);
        int failures = 0;
        for (int i = 0; i < 1000; i++) {
            byte[] stream = original.clone();
            // The start has the most complicated parts
            stream[random.nextInt((i % 2 == 0) ? 300 : stream.length)] ^= (byte) (1 << random.nextInt(8));
            try {
                decode(stream, 25943);
            } catch (IOException ex) {
                failures++;
            }
        }
        assertTrue(failures > 500);
    }

    /**
     * The expected checksums are for all 121 changes of a word after each other, exactly like the specification describes them. The words are in English, Arabic, Thai, and the last ones of the shortest and the longest length.
     */
    @ParameterizedTest
    @CsvSource({"8, 0, 1172, 51a6e850", "8, 671, 1172, c9a786e6", "9, 808, 1291, e295a131", "4, 1023, 712, 2aa4cbf3", "24, 31, 3106, f957c7f6"})
    void changesWordsOfTheDictionary(int length, int word, int size, String checksum) throws IOException {
        BrotliDictionary dictionary = BrotliDictionary.load();
        // Words with 4 letters have 1024 numbers, the ones with 24 only 32
        int numbers = (length < 10) ? 1024 : 32;
        byte[] result = new byte[size];
        int position = 0;
        for (int change = 0; change < 121; change++) position += dictionary.write(length, (change * numbers) + word, result, position, size);
        assertEquals(size, position);
        assertEquals(Long.parseLong(checksum, 16), checksum(result));
        assertThrows(IOException.class, () -> dictionary.write(length, 121 * numbers, new byte[100], 0, 100));
        assertThrows(IOException.class, () -> dictionary.write(length, 0, new byte[100], 0, length - 1));
    }

}
