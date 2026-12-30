package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.matroska.MatroskaDemuxer;
import de.keksuccino.persephone.media.video.matroska.MatroskaWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reads the subtitle tracks of small MKV files. The style of the ASS tracks wants a font with the name "Squares", whose letter A is a filled square.
 */
class ContainerSubtitleReaderTest {

    private static final byte[] FONT = Base64.getDecoder().decode("AAEAAAAJAAAAAAAAT1MvMgAAAAAAAACcAAAATmNtYXAAAAAAAAAA6gAAACRnbHlmAAAAAAAAAQ4AAAAkaGVhZAAAAAAAAAEyAAAANmhoZWEAAAAAAAABaAAAACRobXR4AAAAAAAAAYwAAAAQbG9jYQ"
            + "AAAAAAAAGcAAAACm1heHAAAAAAAAABpgAAACBuYW1lAAAAAAAAAcYAAABUAAAAAAGQAAAAAAAAAAAAAAAAAAAAAAAAAAAAMgD6AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAC"
            + "vP7UAAADIADIAAAAAQADAAEAAAAMAAQAGAAAAAIAAAAAAAAAQQAAAEH/wAAAAAEAZAAAAZABLAADAAABAQEBAGQAAAEsAAAAAAEsAAD+1AAAAAAAAAAAAAAAAAAAAAAAAAAAA+gAAAAAAAAAAAAAAA"
            + "AAAAAA//b/OAOEAyAAAAAAAAAAAAAAAAAAAAMg/zgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAEAfQAAAJYAGQCvAAAAyAAAAAAAAAAEQARABEAAQAAAAQAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
            + "AAAAAAAAAAMAKgADAAEECQABAA4AAAADAAEECQAEAA4ADgADAAEECQAGAA4AHABTAHEAdQBhAHIAZQBzAFMAcQB1AGEAcgBlAHMAUwBxAHUAYQByAGUAcw==");
    private static final byte[] HEADER = """
            [Script Info]
            PlayResX: 320
            PlayResY: 180

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, BorderStyle, Outline, Shadow, Alignment
            Style: Default,Squares,100,&H00FFFFFF,1,0,0,5

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            """.getBytes(StandardCharsets.US_ASCII);
    private static final List<byte[]> EVENTS = List.of(createEvent(0), createEvent(1), createEvent(2));
    private static final int EVENT_MILLIS = 2000;

    private static byte[] createEvent(int number) {
        return (number + ",0,Default,,0,0,0,,A").getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] createFile(boolean attachmentsAtEnd, byte[]... attachments) {
        return MatroskaWriter.subtitledVideoFile("S_TEXT/ASS", HEADER, EVENTS, EVENT_MILLIS, attachmentsAtEnd, attachments);
    }

    /**
     * @param track 0 or 1.
     */
    @NotNull
    private static ContainerSubtitleReader open(@NotNull RecordingBytes bytes, int track) throws IOException {
        MatroskaDemuxer demuxer = new MatroskaDemuxer(bytes);
        return new ContainerSubtitleReader(demuxer, bytes, demuxer.getSubtitleTracks().get(track).track(), SubtitleOptions.DEFAULT.withSystemFonts(false));
    }

    /**
     * How much of the area of the first subtitles is visible, from 0 to 1. The font of the video fills it, normal letters don't.
     */
    private static double getCoverage(@NotNull ContainerSubtitleReader subtitles) throws IOException {
        Packet packet = subtitles.read();
        subtitles.getRenderer().add(packet.data(), packet.offset(), packet.size(), packet.timestampNanos(), packet.durationNanos());
        List<SubtitleImage> images = subtitles.getRenderer().render(0L, new SubtitleCanvas(320, 180, 320, 180));
        assertEquals(1, images.size());
        SubtitleImage image = images.get(0);
        long visible = 0L;
        for (int i = 0; i < (image.width() * image.height()); i++) visible += image.pixels()[i] >>> 24;
        return visible / (255.0D * image.width() * image.height());
    }

    @Test
    void onlyThePacketsOfTheTrackComeInTheRightOrder() throws IOException {
        for (int track = 0; track < 2; track++) {
            try (ContainerSubtitleReader subtitles = open(new RecordingBytes(createFile(false)), track)) {
                for (int start : new int[]{0, 0, 2, 1}) {
                    subtitles.seek(start * EVENT_MILLIS * 1_000_000L);
                    for (int i = start; i < EVENTS.size(); i++) {
                        Packet packet = subtitles.read();
                        String text = new String(packet.data(), packet.offset(), packet.size(), StandardCharsets.US_ASCII);
                        assertEquals(new String(EVENTS.get(i), StandardCharsets.US_ASCII) + ((track == 1) ? "2" : ""), text);
                        assertEquals(TrackType.SUBTITLES, packet.track());
                        assertEquals(i * EVENT_MILLIS * 1_000_000L, packet.timestampNanos());
                        assertEquals(EVENT_MILLIS * 1_000_000L, packet.durationNanos());
                    }
                    assertNull(subtitles.read());
                }
            }
        }
    }

    @Test
    void fontsOfTheVideoGetUsedAndPicturesIgnored() throws IOException {
        byte[] picture = new byte[5000];
        Arrays.fill(picture, (byte) 77);
        // Many files don't tell the right type for their fonts
        RecordingBytes bytes = new RecordingBytes(createFile(false, MatroskaWriter.attachment("cover.png", "image/png", picture), MatroskaWriter.attachment("squares.ttf", "application/octet-stream", FONT)));
        try (ContainerSubtitleReader subtitles = open(bytes, 0)) {
            assertTrue(getCoverage(subtitles) > 0.9D);
            // Looking for the next header can touch the first bytes
            assertTrue(bytes.countReadBytes(picture) < 50);
            assertEquals(FONT.length, bytes.countReadBytes(FONT));
        }
        try (ContainerSubtitleReader subtitles = open(new RecordingBytes(createFile(false)), 0)) {
            assertTrue(getCoverage(subtitles) < 0.6D);
        }
    }

    /**
     * All formats with text can name a font of the video. Otherwise, nobody even looks at it.
     */
    @ParameterizedTest
    @CsvSource({"S_TEXT/WEBVTT, <b>A</b>, <i>A</i>", "S_TEXT/UTF8, <font face=Squares size=150>A</font>, <font size=150>A</font>"})
    void otherFormatsCanUseFontsOfTheVideoToo(String codecId, String text, String normalText) throws IOException {
        byte[] header = "WEBVTT\n\nSTYLE\n::cue { background: none; font-size: 400px }\n::cue(b) { font-family: Squares }".getBytes(StandardCharsets.US_ASCII);
        for (String event : new String[] {text, normalText}) {
            RecordingBytes bytes = new RecordingBytes(MatroskaWriter.subtitledVideoFile(codecId, header, List.of(event.getBytes(StandardCharsets.US_ASCII)), EVENT_MILLIS, false, MatroskaWriter.attachment("squares.ttf", "font/ttf", FONT)));
            try (ContainerSubtitleReader subtitles = open(bytes, 0)) {
                double coverage = getCoverage(subtitles);
                boolean named = event.equals(text);
                assertEquals(named, coverage > 0.9D);
                assertEquals(named, bytes.countReadBytes(FONT) == FONT.length);
            }
        }
    }

    /**
     * Real fonts have several megabytes, so only the needed tables get read.
     */
    @Test
    void largeFontsNeverGetReadCompletely() throws IOException {
        int directorySize = 12 + (16 * FONT[5]);
        int distance = 3_000_000;
        ByteBuffer font = ByteBuffer.allocate(FONT.length + distance);
        font.put(FONT, 0, directorySize).put(directorySize + distance, FONT, directorySize, FONT.length - directorySize);
        for (int table = 0; table < FONT[5]; table++) font.putInt(20 + (16 * table), font.getInt(20 + (16 * table)) + distance);
        RecordingBytes bytes = new RecordingBytes(createFile(false, MatroskaWriter.attachment("squares.ttf", "font/ttf", font.array())));
        try (ContainerSubtitleReader subtitles = open(bytes, 0)) {
            assertTrue(getCoverage(subtitles) > 0.9D);
            assertTrue(bytes.countReadBytes(font.array()) < 100_000);
        }
    }

    @Test
    void brokenFontsDoNotBreakAnything() throws IOException {
        byte[] cutOff = Arrays.copyOf(FONT, 200);
        try (ContainerSubtitleReader subtitles = open(new RecordingBytes(createFile(false, MatroskaWriter.attachment("a.ttf", "font/ttf", new byte[300]), MatroskaWriter.attachment("b.ttf", "font/ttf", cutOff), MatroskaWriter.attachment("c.ttf", "font/ttf", new byte[0]), MatroskaWriter.attachment("squares.ttf", "font/ttf", FONT))), 0)) {
            assertTrue(getCoverage(subtitles) > 0.9D);
        }
        try (ContainerSubtitleReader subtitles = open(new RecordingBytes(createFile(false, MatroskaWriter.attachment("b.ttf", "font/ttf", cutOff))), 0)) {
            assertTrue(getCoverage(subtitles) < 0.6D);
        }
    }

    @Test
    void nothingWaitsForFontsThatAreNotDownloadedYet() throws IOException {
        byte[] file = createFile(true, MatroskaWriter.attachment("squares.ttf", "font/ttf", FONT));
        RecordingBytes bytes = new RecordingBytes(file);
        bytes.downloaded = file.length - FONT.length;
        try (ContainerSubtitleReader subtitles = open(bytes, 0)) {
            assertTrue(getCoverage(subtitles) < 0.6D);
        }
        try (ContainerSubtitleReader subtitles = open(new RecordingBytes(file), 0)) {
            assertTrue(getCoverage(subtitles) > 0.9D);
        }
    }

    @Test
    void theFileGetsClosedInAnyCase() throws IOException {
        RecordingBytes bytes = new RecordingBytes(createFile(false));
        open(bytes, 0).close();
        assertTrue(bytes.closed);
        RecordingBytes otherBytes = new RecordingBytes(createFile(false));
        TrackInfo unknown = new TrackInfo(99L, TrackType.SUBTITLES, "ASS", null, null, Set.of(), null);
        otherBytes.closeProblem = new IOException();
        IllegalArgumentException problem = assertThrows(IllegalArgumentException.class, () -> new ContainerSubtitleReader(new MatroskaDemuxer(otherBytes), otherBytes, unknown, SubtitleOptions.DEFAULT));
        assertTrue(otherBytes.closed);
        assertArrayEquals(new Throwable[]{otherBytes.closeProblem}, problem.getSuppressed());
    }

    /**
     * Knows which parts of the file somebody read, and fails instead of waiting for a download.
     */
    private static final class RecordingBytes implements ByteSource {

        private final byte[] data;
        private final boolean[] read;
        private int downloaded;
        private boolean closed;
        @Nullable
        private IOException closeProblem;

        private RecordingBytes(byte @NotNull [] data) {
            this.data = data;
            this.read = new boolean[data.length];
            this.downloaded = data.length;
        }

        /**
         * @param part Something that is in the file.
         */
        private int countReadBytes(byte @NotNull [] part) {
            int start = 0;
            while (!Arrays.equals(this.data, start, start + part.length, part, 0, part.length)) start++;
            int count = 0;
            for (int i = start; i < (start + part.length); i++) count += this.read[i] ? 1 : 0;
            return count;
        }

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) {
            if (position >= this.data.length) return -1;
            if (position >= this.downloaded) throw new AssertionError("Waits for byte " + position);
            int count = (int) Math.min(length, this.downloaded - position);
            System.arraycopy(this.data, (int) position, target, offset, count);
            Arrays.fill(this.read, (int) position, (int) position + count, true);
            return count;
        }

        @Override
        public long size() {
            return (this.downloaded == this.data.length) ? this.data.length : -1L;
        }

        @Override
        public long available(long position) {
            return (this.downloaded == this.data.length) ? Long.MAX_VALUE : Math.max(0L, this.downloaded - position);
        }

        @Override
        public void close() throws IOException {
            this.closed = true;
            if (this.closeProblem != null) throw this.closeProblem;
        }

    }

}
