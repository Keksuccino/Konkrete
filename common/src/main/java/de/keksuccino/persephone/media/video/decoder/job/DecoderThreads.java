package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.system.OperatingSystem;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The worker threads that all video decoders share, so several videos at the same time don't start more threads than the computer has cores. The threads start with the first decoder and end a few
 * seconds after the last one got closed. They sleep while there is nothing to do.<br><br>
 *
 * Every thread does the same again and again: it takes the {@link #lock}, asks the decoders for a task, gives the lock back and runs the task. The
 * {@link de.keksuccino.persephone.media.video.decoder.job package} describes the way of a frame through all classes, and the rules for everything that runs on these threads.<br><br>
 *
 * <b>The most urgent work comes first.</b> A video that plays needs its pictures at a certain time and not as fast as possible, see {@link ThreadedDecoder#setPace}. The threads work on these videos in the order of their
 * deadlines, and then all others take turns.<br><br>
 *
 * <b>Not all threads work all the time</b>, except if the render thread has priority anyway, see {@link #limited}. The {@link WorkPlan} only lets as many threads work as necessary for all videos together, so the game has the other
 * cores for itself. After every task, the plan gets made again, so it reacts within a few milliseconds. As long as a decoder without a pace has something to do, all threads work.<br><br>
 *
 * <b>Background decoders</b> ({@link ThreadedDecoder#setBackground()}) only fill the time that nobody else needs:
 * <ul>
 *     <li>Their tasks only start while no task of a normal decoder waits or runs. A task that runs already goes on until its end, so in the worst case, a video has one thread less for as long as
 *     that takes. On computers with a single worker thread, it has to wait for that task.</li>
 *     <li>Only one of their tasks runs at a time, no matter how many threads and background decoders there are.</li>
 *     <li>They have the same priority as all others, see {@link #lock}. Work that shouldn't slow down the game has to make pauses instead.</li>
 * </ul>
 */
public final class DecoderThreads {

    /** System property for the number of threads, for testing. */
    private static final String THREADS_PROPERTY = "persephone.video.threads";
    private static final int MAX_THREADS = 8;
    /** The game only gives its render thread a higher priority if the computer has more processors than this. */
    private static final int MAX_EQUAL_PROCESSORS = 4;
    private static final long IDLE_SECONDS = 10L;
    /** How long a worker waits until it tries something again that failed because the memory is full. */
    private static final long MEMORY_WAIT_NANOS = 5_000_000L;

    public static final DecoderThreads INSTANCE = new DecoderThreads();

    /**
     * Guards the state of all decoders and their jobs: which jobs and pictures there are, and which of their tasks wait, run or are done. There is only this one lock for all videos. It's held for
     * picking, finishing and pausing tasks, but never while a task runs. Code that holds it has to be fast and must not work on pixels, because the threads of all other videos can't get new tasks in
     * the meantime.<br><br>
     *
     * <b>Threads with a low priority must never use a decoder</b>, because every use needs this lock. While enough other threads are busy, for example because a world gets loaded, Windows can stop them for seconds. If that
     * happens to one that has the lock, all videos stand still for the same time. That's why the workers have a normal priority for every kind of work, and also the threads of the player and of the warm-up.
     */
    public final ReentrantLock lock = new ReentrantLock();
    /**
     * Gets signaled when a frame or an output picture is complete, and when a decoder gets closed. The threads that use the decoders wait for it, never the workers. All decoders share it, so a thread
     * that wakes up has to check if something changed for its own decoder, and wait again if not.
     */
    public final Condition completed = this.lock.newCondition();
    /** All normal decoders, in the order in which they get asked for tasks. */
    private final List<ThreadedDecoder<?>> decoders = new ArrayList<>();
    private final List<ThreadedDecoder<?>> backgroundDecoders = new ArrayList<>();
    /** The scratch objects of all background tasks, see {@link DecoderWorker#getTools}. Only one of these tasks runs at a time, so they can share them. */
    final Map<Class<?>, Object> backgroundTools = new HashMap<>();
    private final int maxThreads = Math.max(1, Integer.getInteger(THREADS_PROPERTY, Math.min(MAX_THREADS, Runtime.getRuntime().availableProcessors() - 1)));
    private int threads;
    /**
     * If only as many threads work as the {@link WorkPlan} wants. That's necessary where a busy worker can take the core of the render thread: many of them at once make the longest frames of the game up to twice as long there. macOS
     * and Linux ignore the priorities of Java threads, so it's always the case there. On Windows, the render thread comes first because of its higher priority, but it only has one if the computer has more than 4 processors. With that,
     * the game runs just as smooth with all threads, they need about the same CPU time, and the pictures are finished earlier.<br>
     * Guarded by the lock. Only tests change it, because they must not depend on the computer.
     */
    boolean limited = !OperatingSystem.isWindows() || (Runtime.getRuntime().availableProcessors() <= MAX_EQUAL_PROCESSORS);
    private final WorkPlan plan = new WorkPlan();
    /** How many tasks of normal decoders may run at the same time, see {@link #limited}. At least 1. */
    private int maxRunningTasks = 1;
    /** Number of tasks of normal decoders that run right now. Can be higher than {@link #maxRunningTasks} for a moment, because tasks don't get stopped. */
    private int runningTasks;
    private boolean backgroundTaskRunning;
    private long startedFrames;
    /** The sleeping threads. The one that fell asleep last wakes up first, because the caches of its core still have a part of its data, and the other cores can keep sleeping. */
    private final ArrayDeque<DecoderWorker> idleThreads = new ArrayDeque<>();
    /** If there is a sleeping thread that is allowed to work. Threads that make progress read it without the lock, so waking nobody up costs nothing. */
    private volatile boolean threadAvailable;

    private DecoderThreads() {
    }

    /**
     * The highest number of worker threads: one less than the computer has cores, but at least 1 and at most 8.
     */
    public int getMaxThreads() {
        return this.maxThreads;
    }

    /**
     * Starts the threads if they don't run yet, and lets them ask the decoder for tasks. They can do that right away, so the decoder has to be ready before.
     */
    void add(@NotNull ThreadedDecoder<?> decoder) {
        this.lock.lock();
        try {
            // Without enough memory this fails. Then the decoder doesn't get added, and only threads that really run count
            this.plan.reserve((this.decoders.size() + 1) * ThreadedDecoder.MAX_ACTIVE_JOBS);
            while (this.threads < this.maxThreads) {
                new DecoderWorker(this, this.threads + 1).start();
                this.threads++;
            }
            this.decoders.add(decoder);
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Turns a normal decoder into a background decoder. Does nothing if it got closed already.
     */
    void setBackground(@NotNull ThreadedDecoder<?> decoder) {
        this.lock.lock();
        try {
            if (this.decoders.remove(decoder)) this.backgroundDecoders.add(decoder);
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * From now on, nobody asks the decoder for tasks anymore. Tasks that run already go on until they end.
     */
    void remove(@NotNull ThreadedDecoder<?> decoder) {
        this.lock.lock();
        try {
            this.decoders.remove(decoder);
            this.backgroundDecoders.remove(decoder);
            this.clearBackgroundTools();
            this.updatePlan();
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * The loop of the worker threads.<br>
     * <b>Nothing in here may allocate memory or throw anything.</b> The memory of the game can be full for a moment because of something completely different. A thread that ends because of that would be missing for all videos
     * afterwards. Everything that can fail belongs into the tasks, because an error there only costs a frame.
     */
    void work(@NotNull DecoderWorker worker) {
        this.lockOnWorker();
        try {
            while (this.waitForTask(worker)) {
                // There could be more to do. Every woken thread does the same, so all of them wake up one after another as long as there is enough work. A background task only starts if there is
                // nothing else to do, and no second one can run next to it, so another thread would wake up for nothing.
                if (!worker.isBackground()) this.wakeThread();
                this.lock.unlock();
                try {
                    worker.runTask();
                } finally {
                    this.lockOnWorker();
                    this.endTask(worker);
                }
            }
        } finally {
            this.threads--;
            this.lock.unlock();
        }
    }

    /**
     * Takes the lock on a worker. Waiting for it needs a bit of memory in older versions of Java. If there is none, this tries it again, because a worker that can't finish its task would block its video forever.
     */
    void lockOnWorker() {
        while (true) {
            try {
                this.lock.lock();
                return;
            } catch (OutOfMemoryError ignored) {
                LockSupport.parkNanos(MEMORY_WAIT_NANOS);
            }
        }
    }

    /**
     * @return False if there was no video for a while, so the thread isn't needed anymore.
     */
    private boolean waitForTask(DecoderWorker worker) {
        while (!this.pick(worker)) {
            worker.awake = false;
            this.idleThreads.addFirst(worker);
            this.updateAvailability();
            try {
                // Running tasks publish their progress first and look for idle threads afterwards. So a thread has to look for tasks once more after it counts as idle, because
                // nobody wakes it up for progress that happened right before.
                if (this.pick(worker)) return true;
                long nanos = TimeUnit.SECONDS.toNanos(IDLE_SECONDS);
                while (!worker.awake && (nanos > 0L)) nanos = worker.wakeUp.awaitNanos(nanos);
                if (!worker.awake && this.decoders.isEmpty() && this.backgroundDecoders.isEmpty()) return false;
            } catch (InterruptedException ignored) {
                // Nobody has a reason to interrupt these threads
            } catch (OutOfMemoryError ignored) {
                // Falling asleep needs a bit of memory in older versions of Java. The lock is still taken then, and nobody could free anything without it
                this.lock.unlock();
                LockSupport.parkNanos(MEMORY_WAIT_NANOS);
                this.lockOnWorker();
            } finally {
                // It's still in there if nobody woke it up
                if (!worker.awake) this.idleThreads.remove(worker);
                worker.awake = true;
                this.updateAvailability();
            }
        }
        return true;
    }

    /**
     * Gives the worker the next task and counts it. {@link #endTask} has to follow when the task is over.<br>
     * Background tasks that can't start now don't get lost: the thread that ends the last task in their way always comes here again afterwards. The same goes for tasks that have to wait because enough threads work already.
     */
    private boolean pick(DecoderWorker worker) {
        if ((this.runningTasks < this.maxRunningTasks) && this.pick(worker, this.decoders)) {
            worker.setBackground(false);
            this.runningTasks++;
            this.updateAvailability();
            return true;
        }
        if ((this.runningTasks > 0) || this.backgroundTaskRunning || !this.pick(worker, this.backgroundDecoders)) return false;
        worker.setBackground(true);
        this.backgroundTaskRunning = true;
        return true;
    }

    private boolean pick(DecoderWorker worker, List<ThreadedDecoder<?>> decoders) {
        for (int i = 0; i < decoders.size(); i++) {
            ThreadedDecoder<?> decoder = decoders.get(i);
            if (!decoder.pick(worker)) continue;
            // The ones without a deadline take turns. The plan doesn't change their order
            if (decoder.getTimeLeft() == ThreadedDecoder.NO_DEADLINE) decoders.add(decoders.remove(i));
            return true;
        }
        return false;
    }

    /**
     * Gets called after every task, also if its decoder got closed in the meantime. So this must only depend on the worker, and never on the decoder.
     */
    private void endTask(DecoderWorker worker) {
        if (worker.isBackground()) {
            this.backgroundTaskRunning = false;
            this.clearBackgroundTools();
        } else {
            this.runningTasks--;
            this.updatePlan();
        }
    }

    /**
     * Frees the scratch objects once nobody needs them anymore. The last background decoder can get closed while one of its tasks still runs and uses them.
     */
    private void clearBackgroundTools() {
        if (this.backgroundDecoders.isEmpty() && !this.backgroundTaskRunning) this.backgroundTools.clear();
    }

    /**
     * Has to get called with the lock after a frame got added to a decoder. {@link #signalWork()} has to follow.
     */
    void onFrameStarted(@NotNull ThreadedDecoder<?> decoder) {
        // Background decoders don't have a plan
        if (!this.decoders.contains(decoder)) return;
        this.startedFrames++;
        this.updatePlan();
    }

    /**
     * How many frames normal decoders started so far, since the game got started. For work in the background that should stop once a video really plays.
     */
    public long getStartedFrames() {
        this.lock.lock();
        try {
            return this.startedFrames;
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * If any video plays right now, so its decoder has a pace. For work in the background that should wait until nobody needs the computer.
     */
    public boolean hasPlayingDecoders() {
        this.lock.lock();
        try {
            for (ThreadedDecoder<?> decoder : this.decoders) {
                if (decoder.hasPace()) return true;
            }
            return false;
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * If any normal decoder works on a frame right now. That's also the case for a video that doesn't play yet, while somebody waits for its first pictures.
     */
    public boolean hasBusyDecoders() {
        this.lock.lock();
        try {
            for (ThreadedDecoder<?> decoder : this.decoders) {
                if (decoder.isBusy()) return true;
            }
            return false;
        } finally {
            this.lock.unlock();
        }
    }

    // The plan

    /**
     * Decides again how many threads may work, and which video comes first. Has to get called with the lock whenever something changes that matters for that.
     *
     * @return If more threads are allowed than before. Then {@link #signalWork()} has to follow, except for a worker that looks for its next task anyway.
     */
    boolean updatePlan() {
        int before = this.maxRunningTasks;
        this.fillPlan();
        this.maxRunningTasks = this.limited ? this.plan.findThreads(this.maxThreads) : this.maxThreads;
        this.updateAvailability();
        // There are only a few of them, and most of the time they are in the right order already. Decoders without a deadline come last and keep their order
        for (int i = 1; i < this.decoders.size(); i++) {
            ThreadedDecoder<?> decoder = this.decoders.get(i);
            int index = i;
            for (; (index > 0) && (this.decoders.get(index - 1).getTimeLeft() > decoder.getTimeLeft()); index--) this.decoders.set(index, this.decoders.get(index - 1));
            this.decoders.set(index, decoder);
        }
        return this.maxRunningTasks > before;
    }

    private void fillPlan() {
        long now = System.nanoTime();
        this.plan.clear();
        for (int i = 0; i < this.decoders.size(); i++) this.decoders.get(i).addTo(this.plan, now);
    }

    /**
     * How long all threads together would need until another frame is finished, see {@link WorkPlan#estimateNanos}. Needs the lock.
     *
     * @param nanos How long the frame takes on a single thread.
     * @param timeLeft Nanoseconds until it should be finished, or {@link ThreadedDecoder#NO_DEADLINE}.
     */
    long estimateNanos(double nanos, double timeLeft) {
        this.fillPlan();
        return (long) this.plan.estimateNanos(nanos, timeLeft, this.maxThreads);
    }

    /**
     * See {@link de.keksuccino.persephone.media.video.decoder.VideoDecoder#getLoad()}.
     */
    double getLoad() {
        this.lock.lock();
        try {
            double threads = 0.0D;
            for (int i = 0; i < this.decoders.size(); i++) threads += this.decoders.get(i).getNeededThreads();
            return (threads * WorkPlan.MARGIN) / this.maxThreads;
        } finally {
            this.lock.unlock();
        }
    }

    // Waking up threads

    /**
     * Wakes up a sleeping thread, if there is one that is allowed to work, because something changed that other tasks may have waited for. One call is enough, because every thread that finds a task wakes up the next one.
     * Can get called with and without the {@link #lock}.<br>
     * <b>Always make the change visible to other threads first, and call this afterwards.</b> That means after a volatile or atomic write, or after a change with the lock. In the wrong order, a
     * thread that is just falling asleep can miss the change. It only looks again after 10 seconds then, and the video can stand still for that long.
     */
    public void signalWork() {
        if (!this.threadAvailable) return;
        // The progress of a background task only matters to its own decoder, and its thread looks for the next task on its own
        if ((Thread.currentThread() instanceof DecoderWorker worker) && worker.isBackground()) return;
        this.lock.lock();
        try {
            this.wakeThread();
        } finally {
            this.lock.unlock();
        }
    }

    private void wakeThread() {
        if (!this.threadAvailable) return;
        DecoderWorker worker = this.idleThreads.removeFirst();
        worker.awake = true;
        worker.wakeUp.signal();
        this.updateAvailability();
    }

    /**
     * Has to get called after every change of the values in here. If this is too late, a thread that made progress could think that nobody can do the next task.
     */
    private void updateAvailability() {
        this.threadAvailable = !this.idleThreads.isEmpty() && (this.runningTasks < this.maxRunningTasks);
    }

}
