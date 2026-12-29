package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;

/**
 * Work that is split into tasks, which run on the {@link DecoderThreads}. Codecs don't extend this class directly, but {@link FrameJob} for decoding a frame, or {@link OutputJob} for finishing a
 * picture after that.
 */
public abstract class DecoderJob {

    /**
     * Runs a task that the job gave to the worker before with {@link DecoderWorker#assign}. Gets called without holding the lock of the threads.<br>
     * <b>Must never throw anything, not even an error.</b> That would end the thread, and the job would wait forever for the end of the task. So implementations have to catch everything, take the
     * lock afterwards and mark the task as over.
     *
     * @param worker The thread that the method runs on.
     * @param task The kind of task, exactly like the job passed it to {@link DecoderWorker#assign}.
     * @param index Which part of the picture it is about, for example a row or a tile. Also comes from {@link DecoderWorker#assign}.
     */
    protected abstract void run(@NotNull DecoderWorker worker, int task, int index);

}
