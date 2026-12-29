package de.keksuccino.persephone.rendering.glsl;

import net.minecraft.client.DeltaTracker;
import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class GlslTimeTest {

    private static final long SECOND = 1_000_000_000L;

    @Test
    void theClockStartsAtZeroAndFollowsTheSpeed() {
        GlslClock clock = new GlslClock();
        // The start of nanoTime is random and can also be negative
        clock.update(-5L * SECOND, 1.0F, false);
        assertEquals(0.0D, clock.getSeconds());
        assertEquals(0.0F, clock.getFrameRate());
        clock.update(-4L * SECOND, 0.5F, false);
        assertEquals(0.5D, clock.getSeconds());
        assertEquals(0.5F, clock.getFrameSeconds());
        assertEquals(1.0F, clock.getFrameRate());
    }

    @Test
    void theClockStandsStillWhilePausedOrNotRendered() {
        GlslClock clock = new GlslClock();
        clock.setSeconds(10.0D);
        clock.update(0L, 1.0F, false);
        clock.update(SECOND, 1.0F, true);
        assertEquals(10.0D, clock.getSeconds());
        assertEquals(0.0F, clock.getFrameSeconds());
        // The shader wasn't visible for a while
        clock.update(60L * SECOND, 1.0F, false);
        assertEquals(10.0D, clock.getSeconds());
        clock.update(61L * SECOND, 1.0F, false);
        assertEquals(11.0D, clock.getSeconds());
        clock.stop();
        clock.update(62L * SECOND, 1.0F, false);
        assertEquals(11.0D, clock.getSeconds());
        assertEquals(0.0F, clock.getFrameSeconds());
    }

    @Test
    void thePartialTickIsTheProgressBetweenTwoTicks() {
        DeltaTracker.Timer timer = new DeltaTracker.Timer(20.0F, 0L, millisPerTick -> millisPerTick);
        ByteBuffer uniforms = ByteBuffer.allocate(GlslBuiltIn.getEnd()).order(ByteOrder.nativeOrder());
        int offset = GlslBuiltIn.PARTIAL_TICK.createUniform("mc", "Test").getOffset();
        timer.updateFrozenState(true);

        timer.advanceGameTime(75L);
        GlslFrame.writeTicks(uniforms, timer);
        assertEquals(0.5F, uniforms.getFloat(offset));
        assertEquals(1.5F, uniforms.getFloat(offset + 4));

        timer.advanceGameTime(85L);
        GlslFrame.writeTicks(uniforms, timer);
        assertEquals(0.7F, uniforms.getFloat(offset), 0.0001F);
        assertEquals(0.2F, uniforms.getFloat(offset + 4), 0.0001F);
    }

    @Test
    void theDateIsInTheZoneOfTheUserAndOnlyGetsCalculatedOncePerSecond() {
        AtomicInteger calculations = new AtomicInteger();
        ZoneId zone = ZoneOffset.ofHours(2);
        long millis = ZonedDateTime.of(2026, 1, 1, 13, 5, 9, 250_000_000, zone).toInstant().toEpochMilli();
        GlslDate date = new GlslDate();
        for (long time : new long[]{millis - 100L, millis}) {
            date.update(time, () -> {
                calculations.incrementAndGet();
                return zone;
            });
        }
        assertEquals(1, calculations.get());

        ByteBuffer buffer = ByteBuffer.allocate(GlslEnvironment.DEFAULT.getUniformsEnd()).order(ByteOrder.nativeOrder());
        date.write(buffer);
        assertArrayEquals(new float[]{2026.0F, 1.0F, 1.0F, (13 * 3600) + (5 * 60) + 9.25F}, new float[]{buffer.getFloat(getOffset("iDate")), buffer.getFloat(getOffset("iDate") + 4), buffer.getFloat(getOffset("iDate") + 8), buffer.getFloat(getOffset("iDate") + 12)});
        assertEquals(4, buffer.getInt(getOffset("mcDateParts") + 12));
        assertEquals(250, buffer.getInt(getOffset("mcTimeParts") + 12));
        assertEquals(1, buffer.getInt(getOffset("mcDayOfYear")));
        assertEquals(1, buffer.getInt(getOffset("mcWeekOfYear")));
        assertEquals((int)(millis / 1000L), buffer.getInt(getOffset("mcUnixTimeSeconds")));
    }

    private static int getOffset(String uniform) {
        return GlslEnvironment.DEFAULT.getUniform(uniform).getOffset();
    }

}
