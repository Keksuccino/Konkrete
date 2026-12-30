package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.ByteSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Compares everything with a list of all samples, which nobody would want to have for a long video.
 */
@Timeout(20)
class SampleTableTest {

    private static final int SAMPLES = 40_000;
    private static final int JUMPS = 4000;
    /** Real files have small differences between the offsets, which never change the order of the samples. Half of them are negative. */
    private static final int MAX_OFFSET = 10;

    private final Random random = new Random(1);
    private final long[] positions = new long[SAMPLES];
    private final int[] sizes = new int[SAMPLES];
    private final long[] times = new long[SAMPLES];
    private final int[] durations = new int[SAMPLES];
    private final int[] descriptions = new int[SAMPLES];
    private final int[] keyFrames = new int[SAMPLES];
    /** If reads of the source fail from time to time. */
    private boolean failing;

    /**
     * @param longestRun How many samples can have the same values. The tables of real files have a few long runs or thousands of short ones.
     * @param samplesPerChunk The largest number of samples in a chunk.
     * @param offset By how much all samples get shown later than they get decoded.
     */
    @ParameterizedTest
    @CsvSource({"1, 1, 0, false", "3, 5, 0, false", "3, 5, 9000, true", "5000, 300, 9000, false", "100000, 100000, 0, true"})
    void knowsAllSamplesInAnyOrder(int longestRun, int samplesPerChunk, int offset, boolean failing) throws IOException {
        SampleTable table = this.create(longestRun, samplesPerChunk, offset);
        this.failing = failing;

        for (int i = 0; i < SAMPLES; i++) this.assertSample(table, i);
        for (int i = 0; i < JUMPS; i++) {
            // Some jumps are far, others are small steps in both directions
            int start = this.random.nextInt(SAMPLES);
            for (int step = 0; step < 3; step++) this.assertSample(table, Math.max(0, Math.min(SAMPLES - 1, start + this.random.nextInt(21) - 10)));
        }
        for (int i = 0; i < JUMPS; i++) {
            long time = this.times[this.random.nextInt(SAMPLES)] + this.random.nextInt(41) - 20;
            assertEquals(this.findSample(time), this.retry(() -> table.findSample(time)));
        }
        assertFalse(this.retry(() -> table.load(SAMPLES)));
        assertFalse(this.retry(() -> table.load(-1)));
        assertEquals(-1, this.retry(() -> table.findSample(Long.MIN_VALUE)));
        assertEquals(SAMPLES - 1, this.retry(() -> table.findSample(Long.MAX_VALUE)));
        assertEquals(this.times[SAMPLES - 1] + this.durations[SAMPLES - 1], this.retry(table::findEnd));
        long end = this.positions[SAMPLES - 1] + this.sizes[SAMPLES - 1];
        assertFalse(this.retry(() -> table.isCutOff(end)));
        assertTrue(this.retry(() -> table.isCutOff(end - 1)));
    }

    /**
     * Broken files can have a table that says when samples get shown, but none with their durations. All samples get decoded at 0 then.
     */
    @Test
    void samplesCanHaveNoDurations() throws IOException {
        BoxReader reader = new BoxReader(new ArrayByteSource(ints(10, 500)));
        SampleSizes sizes = new SampleSizes(reader, new SampleSizes.Header(0, 0, 0, 5, 10));
        SampleTable table = new SampleTable(sizes, new DecodingTimes(new Table(reader)), new TimeOffsets(table(reader, 0, 8, 8)), new SampleChunks(new Table(reader)), new Table(reader), false, null);
        assertEquals(-1, table.findSample(499));
        assertEquals(9, table.findSample(500));
    }

    private interface Call<T> {

        T get() throws IOException;

    }

    /**
     * A failed read must not change anything, so the same call just gets repeated.
     */
    private <T> T retry(Call<T> call) {
        while (true) {
            try {
                return call.get();
            } catch (IOException ex) {
                assertTrue(this.failing);
            }
        }
    }

    private void assertSample(SampleTable table, int sample) {
        assertTrue(this.retry(() -> table.load(sample)));
        List<Object> expected = List.of(this.positions[sample], (long) this.sizes[sample], this.times[sample], (long) this.durations[sample], this.descriptions[sample], this.keyFrames[sample] == sample, this.keyFrames[sample]);
        assertEquals(expected, List.of(table.getPosition(), table.getSize(), this.retry(table::getTime), this.retry(table::getDuration), table.getDescription(), this.retry(table::isKeyFrame), this.retry(() -> table.findKeyFrame(sample))), "sample " + sample);
    }

    private int findSample(long time) {
        int index = Arrays.binarySearch(this.times, time);
        return (index >= 0) ? index : -index - 2;
    }

    private SampleTable create(int longestRun, int samplesPerChunk, int offset) {
        int[] durations = this.createRuns(longestRun, 2 * MAX_OFFSET, 100);
        int[] offsets = this.createRuns(longestRun, offset - MAX_OFFSET / 2, offset + MAX_OFFSET / 2);
        long time = 0;
        for (int i = 0; i < SAMPLES; i++) {
            this.durations[i] = durations[i];
            this.times[i] = time + offsets[i];
            time += durations[i];
            this.sizes[i] = 1 + this.random.nextInt(3000);
            this.keyFrames[i] = (i == 0 || this.random.nextInt(50) == 0) ? i : this.keyFrames[i - 1];
        }

        int[] chunkSizes = new int[SAMPLES];
        int[] chunkDescriptions = new int[SAMPLES];
        long[] chunkPositions = new long[SAMPLES];
        int chunks = 0;
        long position = 5000;
        for (int i = 0; i < SAMPLES; chunks++) {
            // Often the same as the one before, so there are runs
            boolean same = chunks > 0 && this.random.nextInt(3) > 0;
            chunkSizes[chunks] = Math.min(SAMPLES - i, same ? chunkSizes[chunks - 1] : 1 + this.random.nextInt(samplesPerChunk));
            chunkDescriptions[chunks] = same ? chunkDescriptions[chunks - 1] : 1 + this.random.nextInt(2);
            chunkPositions[chunks] = position;
            for (int end = i + chunkSizes[chunks]; i < end; i++) {
                this.positions[i] = position;
                this.descriptions[i] = chunkDescriptions[chunks];
                position += this.sizes[i];
            }
            position += this.random.nextInt(1000) * 10_000_000L;
        }

        BoxReader reader = new BoxReader(new Source(join(runs(durations), runs(offsets), chunkRuns(chunkSizes, chunkDescriptions, chunks), ints(this.sizes), longs(Arrays.copyOf(chunkPositions, chunks)), this.keyFrameNumbers())));
        Table timeTable = table(reader, 0, runs(durations).length, 8);
        Table offsetTable = table(reader, timeTable.size() * 8L, runs(offsets).length, 8);
        long chunkStart = (timeTable.size() + offsetTable.size()) * 8L;
        Table chunkTable = table(reader, chunkStart, chunkRuns(chunkSizes, chunkDescriptions, chunks).length, 12);
        long sizeStart = chunkStart + chunkTable.size() * 12L;
        long positionStart = sizeStart + SAMPLES * 4L;
        SampleSizes sizes = new SampleSizes(reader, new SampleSizes.Header(sizeStart, positionStart, 32, 0, SAMPLES));
        Table positionTable = table(reader, positionStart, chunks * 8, 8);
        Table keyFrameTable = table(reader, positionStart + chunks * 8L, this.keyFrameNumbers().length, 4);
        return new SampleTable(sizes, new DecodingTimes(timeTable), new TimeOffsets(offsetTable), new SampleChunks(chunkTable), positionTable, true, keyFrameTable);
    }

    private static Table table(BoxReader reader, long position, int bytes, int entrySize) {
        return new Table(reader, position, position + bytes, entrySize, bytes / entrySize);
    }

    private int[] createRuns(int longestRun, int min, int max) {
        int[] values = new int[SAMPLES];
        for (int i = 0; i < SAMPLES; ) {
            int value = min + this.random.nextInt(max - min);
            for (int end = Math.min(SAMPLES, i + 1 + this.random.nextInt(longestRun)); i < end; i++) values[i] = value;
        }
        return values;
    }

    private static byte[] runs(int[] values) {
        int[] entries = new int[values.length * 2];
        int count = 0;
        for (int i = 0; i < values.length; i++) {
            if (i == 0 || values[i] != values[i - 1]) entries[count++ * 2 + 1] = values[i];
            entries[count * 2 - 2]++;
        }
        return ints(Arrays.copyOf(entries, count * 2));
    }

    private static byte[] chunkRuns(int[] sizes, int[] descriptions, int chunks) {
        int[] entries = new int[chunks * 3];
        int count = 0;
        for (int i = 0; i < chunks; i++) {
            if (i > 0 && sizes[i] == sizes[i - 1] && descriptions[i] == descriptions[i - 1]) continue;
            entries[count++] = i + 1;
            entries[count++] = sizes[i];
            entries[count++] = descriptions[i];
        }
        return ints(Arrays.copyOf(entries, count));
    }

    private byte[] keyFrameNumbers() {
        return ints(Arrays.stream(this.keyFrames).distinct().map(sample -> sample + 1).toArray());
    }

    private final class Source implements ByteSource {

        private final ArrayByteSource data;

        private Source(byte[] data) {
            this.data = new ArrayByteSource(data);
        }

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
            if (SampleTableTest.this.failing && SampleTableTest.this.random.nextInt(4) == 0) throw new IOException("aborted");
            return this.data.read(position, target, offset, length);
        }

        @Override
        public long size() {
            return this.data.size();
        }

        @Override
        public void close() {
        }

    }

}
