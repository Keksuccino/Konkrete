package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A thread that decodes video, with the scratch objects that the codecs need for their tasks. {@link DecoderThreads} starts and ends these threads, and the
 * {@link de.keksuccino.persephone.media.video.decoder.job package} describes what they do.
 */
public final class DecoderWorker extends Thread {

    @NotNull
    private final DecoderThreads threads;
    /** The scratch objects by their class. Every codec has a single one, which only exists once the thread did something for that codec. */
    private final Map<Class<?>, Object> tools = new HashMap<>();

    @Nullable
    private DecoderJob job;
    private int task;
    private int index;

    DecoderWorker(@NotNull DecoderThreads threads, int number) {
        super("Persephone-VideoDecoder-" + number);
        this.threads = threads;
        this.setDaemon(true);
        // The game should win when there aren't enough cores
        this.setPriority(Thread.NORM_PRIORITY - 1);
    }

    /**
     * Returns the scratch objects of a codec that belong to this thread. A thread only runs one task at a time, so a task can use them without any lock. Every call with the same class returns the
     * same object, with everything in it that the last task left there.<br>
     * Tasks must not leave anything in it that points to a frame. The thread can live much longer than the video, and would keep the memory of the frame alive.
     *
     * @param type Every codec has a class of its own for its scratch objects.
     * @param factory Creates the object when the thread needs it for the first time.
     */
    @NotNull
    public <T> T getTools(@NotNull Class<T> type, @NotNull Supplier<T> factory) {
        Object tools = this.tools.get(type);
        if (tools == null) {
            tools = factory.get();
            this.tools.put(type, tools);
        }
        return type.cast(tools);
    }

    /**
     * Sets the task that the thread runs next. Only for the pick methods of a job, which get asked for a task by this thread. They have to return true right after this call, because a second one
     * would replace the task.<br>
     * <b>Frame jobs must never call this directly</b>, but {@link FrameJob#assign}, which also counts the running tasks. {@link OutputJob}s call it and count their tasks on their own.
     *
     * @param task The kind of task, any number that the job understands.
     * @param index The part of the picture that the task is about. The job gets both numbers back in {@link DecoderJob#run}.
     */
    public void assign(@NotNull DecoderJob job, int task, int index) {
        this.job = job;
        this.task = task;
        this.index = index;
    }

    /**
     * Runs the task from {@link #assign}, without the lock.
     */
    void runTask() {
        DecoderJob job = this.job;
        this.job = null;
        if (job != null) job.run(this, this.task, this.index);
    }

    @Override
    public void run() {
        this.threads.work(this);
    }

}
