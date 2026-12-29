package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;

/**
 * Work that is split into tasks, which run on the {@link DecoderThreads}.
 */
public abstract class DecoderJob {

    /**
     * Runs a task that the job gave to the worker before. Gets called without holding the lock of the threads.
     */
    protected abstract void run(@NotNull DecoderWorker worker, int task, int index);

}
