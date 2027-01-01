package de.keksuccino.persephone.audio;

import de.keksuccino.persephone.testing.TestTranslations;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(10)
class MusicTrackTest {

    private static final Identifier FILE = Identifier.parse("minecraft:sounds/music/game/test.ogg");
    private static final int STREAM_ID = 0x12345678;

    private final Language language = Language.getInstance();

    @AfterEach
    void restoreLanguage() {
        Language.inject(this.language);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "C418 - Clark, C418, Clark",
            "Лена Рейн — So Below, Лена Рейн, So Below",
            "C418 – Oxygène, C418, Oxygène",
            "Hyper-Potions - Non-Stop - Part 2, Hyper-Potions, Non-Stop - Part 2",
            "Only a name, -, Only a name",
            "-, -, -"
    })
    void readsNamesInAllLanguages(String translation, String artist, String title) {
        TestTranslations.useTranslations((translation != null) ? Map.of("music.game.test", translation) : Map.of());
        assertEquals(new MusicTrack(FILE, title, artist, null), load("minecraft:music/game/test", ResourceProvider.EMPTY));
    }

    @Test
    void readsTracksOfMods() {
        TestTranslations.useTranslations(Map.of("mymod.music.boss", "Someone - Boss"));
        assertEquals("Boss", load("mymod:music/boss", ResourceProvider.EMPTY).title());
    }

    @Test
    void readsDurationWithoutReadingTheWholeFile() throws IOException {
        byte[] file = createFile(44100, 44100L * 201L, 1_000_000);
        CountingStream seekable = new CountingStream(file, true);
        assertEquals(Duration.ofSeconds(201L), OggDurationReader.read(seekable));
        assertTrue(seekable.readBytes < 100_000, () -> "Read " + seekable.readBytes);
        // Like the files in resource packs
        assertEquals(Duration.ofSeconds(201L), OggDurationReader.read(new CountingStream(file, false)));
        assertEquals(Duration.ofMillis(500L), OggDurationReader.read(new CountingStream(createFile(48000, 24000L, 10), true)));
    }

    @Test
    void brokenFilesHaveNoDuration() {
        byte[] file = createFile(44100, 44100L, 1000);
        byte[] otherFormat = file.clone();
        otherFormat[28] = 'x';
        for (byte[] broken : new byte[][] { {}, Arrays.copyOf(file, 20), Arrays.copyOf(file, 35), otherFormat, createFile(0, 44100L, 1000), createFile(44100, -1L, 0) }) {
            assertNull(load("minecraft:music/game/test", ResourceProvider.fromMap(Map.of(FILE, new Resource(null, () -> new ByteArrayInputStream(broken))))).duration());
        }
        assertNull(load("minecraft:music/game/test", ResourceProvider.fromMap(Map.of(FILE, new Resource(null, () -> { throw new IOException("Expected"); })))).duration());
    }

    private static MusicTrack load(String location, ResourceProvider resources) {
        return MusicTrack.load(new Sound(Identifier.parse(location), null, null, 1, Sound.Type.FILE, true, false, 16), resources).join();
    }

    /**
     * @param lastSample The number in the last page.
     */
    private static byte[] createFile(int sampleRate, long lastSample, int audioSize) {
        ByteBuffer header = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN).put((byte)1).put("vorbis".getBytes(StandardCharsets.US_ASCII)).putInt(0).put((byte)2).putInt(sampleRate);
        byte[] audio = new byte[audioSize];
        new Random(5L).nextBytes(audio);
        ByteBuffer file = ByteBuffer.allocate(audioSize + 500).order(ByteOrder.LITTLE_ENDIAN);
        putPage(file, STREAM_ID, 0L, header.array());
        file.put(audio);
        putPage(file, STREAM_ID, lastSample, new byte[200]);
        // A page in the middle of a packet, and something in the audio that only looks like a page
        putPage(file, STREAM_ID, -1L, new byte[10]);
        putPage(file, 7, 99L, new byte[10]);
        return Arrays.copyOf(file.array(), file.position());
    }

    private static void putPage(ByteBuffer file, int streamId, long sample, byte[] content) {
        file.put("OggS".getBytes(StandardCharsets.US_ASCII)).put((byte)0).put((byte)0).putLong(sample).putInt(streamId).putInt(0).putInt(0).put((byte)1).put((byte)content.length).put(content);
    }

    private static final class CountingStream extends FilterInputStream {

        private final boolean seekable;
        private int readBytes;

        private CountingStream(byte[] data, boolean seekable) {
            super(new ByteArrayInputStream(data));
            this.seekable = seekable;
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            int read = super.read(target, offset, Math.min(length, 5000));
            this.readBytes += Math.max(read, 0);
            return read;
        }

        @Override
        public int available() throws IOException {
            return this.seekable ? super.available() : 0;
        }

    }

}
