package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A thread that decodes video, with the scratch objects that the codecs need for their tasks. See {@link DecoderThreads}.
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
     * Returns the scratch objects of a codec. Jobs must not leave anything in them that keeps the memory of a frame alive.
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
     * Sets the task that the thread runs next.
     */
    public void assign(@NotNull DecoderJob job, int task, int index) {
        this.job = job;
        this.task = task;
        this.index = index;
    }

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
