package de.keksuccino.persephone.media.video.decoder.job;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorkPlanTest {

    private static final int MAX_THREADS = 8;
    private static final double MILLISECOND = 1_000_000.0D;

    private final WorkPlan plan = new WorkPlan();

    WorkPlanTest() {
        this.plan.reserve(8);
    }

    @Test
    void oneThreadStaysReadyWithoutWork() {
        assertEquals(1, this.plan.findThreads(MAX_THREADS));
    }

    @Test
    void theNumberOfThreadsGrowsWithTheWork() {
        for (int threads = 1; threads <= MAX_THREADS; threads++) {
            this.plan.clear();
            // Almost the whole time of these threads
            this.plan.add((threads * 9.9D * MILLISECOND) / WorkPlan.MARGIN, 10.0D * MILLISECOND);
            assertEquals(threads, this.plan.findThreads(MAX_THREADS));
        }
    }

    @Test
    void aHardFrameGetsMoreThreadsBeforeItsTurn() {
        for (int i = 1; i <= 3; i++) this.plan.add(2.0D * MILLISECOND, i * 20.0D * MILLISECOND);
        assertEquals(1, this.plan.findThreads(MAX_THREADS));
        this.plan.add(200.0D * MILLISECOND, 80.0D * MILLISECOND);
        assertEquals(4, this.plan.findThreads(MAX_THREADS));
    }

    @Test
    void workWithALaterDeadlineDoesNotMakeEarlierWorkUrgent() {
        // The order must not matter, because every video adds its frames on its own
        this.plan.add(50.0D * MILLISECOND, 1000.0D * MILLISECOND);
        this.plan.add(10.0D * MILLISECOND, 20.0D * MILLISECOND);
        this.plan.add(1.0D * MILLISECOND, 500.0D * MILLISECOND);
        assertEquals(1, this.plan.findThreads(MAX_THREADS));
    }

    @Test
    void lateAndUrgentWorkGetsAllThreads() {
        this.plan.add(1.0D, -1.0D);
        assertEquals(MAX_THREADS, this.plan.findThreads(MAX_THREADS));
        this.plan.clear();
        this.plan.add(1.0D, 0.0D);
        assertEquals(MAX_THREADS, this.plan.findThreads(MAX_THREADS));
        this.plan.clear();
        this.plan.add(1.0D, 1000.0D * MILLISECOND);
        this.plan.addUrgent(1.0D);
        assertEquals(MAX_THREADS, this.plan.findThreads(MAX_THREADS));
    }

    @Test
    void impossibleWorkGetsAllThreads() {
        this.plan.add(1000.0D * MILLISECOND, 10.0D * MILLISECOND);
        assertEquals(MAX_THREADS, this.plan.findThreads(MAX_THREADS));
        assertEquals(1, this.plan.findThreads(1));
    }

    @Test
    void estimatesContainTheWorkThatComesFirst() {
        for (int i = 0; i < 8; i++) this.plan.add(2.0D * MILLISECOND, i);
        // More space must not change what's in there already
        this.plan.reserve(100);
        for (int i = 8; i < 100; i++) this.plan.add(2.0D * MILLISECOND, i);
        this.plan.addUrgent(100.0D * MILLISECOND);
        assertEquals(100.0D * MILLISECOND * WorkPlan.MARGIN, this.plan.estimateNanos(100.0D * MILLISECOND, ThreadedDecoder.NO_DEADLINE, 4), 1.0D);
        // The threads only start with work without a deadline when nothing else is left
        assertEquals(50.0D * MILLISECOND * WorkPlan.MARGIN, this.plan.estimateNanos(0.0D, 1000.0D, 4), 1.0D);
        assertEquals(5.0D * MILLISECOND * WorkPlan.MARGIN, this.plan.estimateNanos(0.0D, 9.0D, 4), 1.0D);
        assertEquals(MILLISECOND * WorkPlan.MARGIN, this.plan.estimateNanos(4.0D * MILLISECOND, -1.0D, 4), 1.0D);
        this.plan.clear();
        assertEquals(0.0D, this.plan.estimateNanos(0.0D, 0.0D, 4));
    }

}
