package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.Condition;
import java.util.function.Supplier;

/**
 * A thread that decodes video, with the scratch objects that the codecs need for their tasks. {@link DecoderThreads} starts and ends these threads, and the
 * {@link de.keksuccino.persephone.media.video.decoder.job package} describes what they do.
 */
public final class DecoderWorker extends Thread {

    /**
     * The same as the threads of the game that load chunks. The render thread and the server have a higher one if the computer has more than 4 processors. <b>Never use a lower one:</b> Windows gives such threads nearly no time while
     * enough others are busy, so videos would almost stand still whenever a world gets loaded. Where priorities don't protect the game, it keeps its cores in another way, see {@link DecoderThreads#limited}.
     */
    private static final int NORMAL_PRIORITY = NORM_PRIORITY;

    @NotNull
    private final DecoderThreads threads;
    /** The scratch objects by their class. Every codec has a single one, which only exists once the thread did something for that codec. */
    private final Map<Class<?>, Object> tools = new HashMap<>();

    @Nullable
    private FrameJob job;
    private int task;
    private int index;

    /** If the current task belongs to a background decoder. Only this thread uses it. */
    private boolean background;

    /** For sleeping. Every thread has its own one, so {@link DecoderThreads} can choose who wakes up. */
    @NotNull
    final Condition wakeUp;
    /** If somebody woke this thread up since it fell asleep. Guarded by the lock of the threads. */
    boolean awake = true;

    DecoderWorker(@NotNull DecoderThreads threads, int number) {
        super("Persephone-VideoDecoder-" + number);
        this.threads = threads;
        this.wakeUp = threads.lock.newCondition();
        this.setDaemon(true);
        this.setPriority(NORMAL_PRIORITY);
    }

    /**
     * Tells if the next task belongs to a background decoder. Only for {@link DecoderThreads}, on this thread.
     */
    void setBackground(boolean background) {
        this.background = background;
    }

    boolean isBackground() {
        return this.background;
    }

    /**
     * Returns the scratch objects of a codec that belong to this thread. A thread only runs one task at a time, so a task can use them without any lock. Every call with the same class returns the
     * same object, with everything in it that the last task left there.<br>
     * Tasks must not leave anything in it that points to a frame. The thread can live much longer than the video, and would keep the memory of the frame alive.<br><br>
     *
     * Background tasks get other objects than the normal ones. They share them between all threads, and lose them when the last background decoder gets closed.
     *
     * @param type Every codec has a class of its own for its scratch objects.
     * @param factory Creates the object when the thread needs it for the first time.
     */
    @NotNull
    public <T> T getTools(@NotNull Class<T> type, @NotNull Supplier<T> factory) {
        Map<Class<?>, Object> allTools = this.background ? this.threads.backgroundTools : this.tools;
        Object tools = allTools.get(type);
        if (tools == null) {
            tools = factory.get();
            allTools.put(type, tools);
        }
        return type.cast(tools);
    }

    /**
     * Throws the scratch objects of the current task away, so the next one gets new ones. Has to get called after a task ran out of memory: many of these objects have several arrays that grow together, and only some of them could
     * have the new size. All later frames would fail then.
     */
    void forgetTools() {
        (this.background ? this.threads.backgroundTools : this.tools).clear();
    }

    /**
     * Sets the task that the thread runs next. Only for {@link FrameJob#assign}, which also counts the running tasks.
     *
     * @param task The kind of task, any number that the job understands.
     * @param index The part of the picture that the task is about. The job gets both numbers back in {@link FrameJob#run}.
     */
    void assign(@NotNull FrameJob job, int task, int index) {
        this.job = job;
        this.task = task;
        this.index = index;
    }

    /**
     * Runs the task from {@link #assign}, without the lock.
     */
    void runTask() {
        FrameJob job = this.job;
        this.job = null;
        if (job != null) job.run(this, this.task, this.index);
    }

    @Override
    public void run() {
        this.threads.work(this);
    }

}
