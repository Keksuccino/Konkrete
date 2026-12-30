package de.keksuccino.persephone.media.subtitle;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ByteSource;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubtitleRenderersTest {

    private static final String SRT = "1\n00:00:01,000 --> 00:00:02,000\n";
    private static final String ASS = "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,x\n";

    /**
     * When the first subtitle starts, in milliseconds.
     */
    private static long open(byte[] data) throws IOException {
        Source source = new Source(data);
        try (SubtitleRenderer renderer = SubtitleRenderers.open(source, SubtitleOptions.DEFAULT)) {
            return Math.round(renderer.getUnchangedUntil(0L) / 1.0e6);
        } finally {
            assertTrue(source.closed);
        }
    }

    private static long open(String text) throws IOException {
        return open(text.getBytes(StandardCharsets.UTF_8));
    }

    private static Problem getProblem(byte[] data) {
        return assertThrows(VideoFormatException.class, () -> open(data)).getProblem();
    }

    private static Problem getProblem(String text) {
        return getProblem(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void opensTexts() throws IOException {
        for (String text : new String[] {SRT + "x", "\n\n" + SRT + "x", "00:00:01,000 -> 00:00:02,000\nx", "[Script Info]\n[Events]\n" + ASS, "[EVENTS]\r\n" + ASS, "[V4 Styles]\n[Events]\n" + ASS}) {
            for (Charset charset : new Charset[] {StandardCharsets.UTF_8, StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE}) {
                assertEquals(1000L, open(text.getBytes(charset)), text);
                assertEquals(1000L, open(("\uFEFF" + text).getBytes(charset)), text);
            }
        }
    }

    @Test
    void opensWebVtt() throws IOException {
        String text = "WEBVTT\n\n00:01.000 --> 00:02.000\nx";
        for (Charset charset : new Charset[] {StandardCharsets.UTF_8, StandardCharsets.UTF_16LE}) {
            assertEquals(1000L, open(text.getBytes(charset)));
            assertEquals(1000L, open(("\uFEFF" + text.replace("\n", "\r\n")).getBytes(charset)));
        }
        // An empty file is fine too
        assertEquals(Math.round(Long.MAX_VALUE / 1.0e6), open("WEBVTT"));
    }

    @Test
    void isNotConfusedByWordsInTheText() throws IOException {
        for (String text : new String[] {"Made with WebVTT", "WEBVTT", "[Events]", "VobSub index"}) assertEquals(1000L, open(SRT + text + "\n"), text);
    }

    @Test
    void rejectsOtherFormats() {
        for (String start : new String[] {"", "\uFEFF"}) {
            assertEquals(Problem.SUBTITLE_FORMAT, getProblem(start + "# VobSub index file, v7 (do not modify this line!)\n"));
        }
        for (String text : new String[] {"", "x", "P", "{10}{20}x"}) assertEquals(Problem.BROKEN_DATA, getProblem(text));
    }

    @Test
    void rejectsZerosQuickly() {
        // This is what's left of some files after a crash of the computer
        assertTimeoutPreemptively(Duration.ofSeconds(5L), () -> assertEquals(Problem.BROKEN_DATA, getProblem(new byte[1 << 20])));
    }

    @Test
    void tellsTheFirstProblemIfClosingFailsToo() {
        IOException readProblem = new IOException();
        IOException closeProblem = new IOException();
        assertSame(readProblem, assertThrows(IOException.class, () -> SubtitleRenderers.open(new BrokenSource(readProblem, closeProblem), SubtitleOptions.DEFAULT)));
        assertArrayEquals(new Throwable[] {closeProblem}, readProblem.getSuppressed());
        // The file gets closed before anybody looks at the text, so here it's the only problem
        assertSame(closeProblem, assertThrows(IOException.class, () -> SubtitleRenderers.open(new BrokenSource(null, closeProblem), SubtitleOptions.DEFAULT)));
    }

    /**
     * A file in the memory that doesn't know its size and only gives a few bytes at once.
     */
    private static final class Source implements ByteSource {

        private final byte[] data;
        private boolean closed;

        private Source(byte[] data) {
            this.data = data;
        }

        @Override
        public int read(long position, byte[] target, int offset, int length) {
            if (position >= this.data.length) return (length == 0) ? 0 : -1;
            int count = (int) Math.min(Math.min(length, 5000), this.data.length - position);
            System.arraycopy(this.data, (int) position, target, offset, count);
            return count;
        }

        @Override
        public long size() {
            return -1L;
        }

        @Override
        public void close() {
            this.closed = true;
        }

    }

    /**
     * An empty file that can't get closed, and maybe can't get read either.
     */
    private record BrokenSource(IOException readProblem, IOException closeProblem) implements ByteSource {

        @Override
        public int read(long position, byte[] target, int offset, int length) throws IOException {
            if (this.readProblem != null) throw this.readProblem;
            return -1;
        }

        @Override
        public long size() {
            return 0L;
        }

        @Override
        public void close() throws IOException {
            throw this.closeProblem;
        }

    }

}
