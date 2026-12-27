package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.FileTaskProgress;
import org.jetbrains.annotations.Nullable;

/**
 * Counts the bytes of an upload or download. If it has to start again, nothing gets counted twice, so the progress stays the same until it is further than before.
 */
final class ProgressCounter {

    @Nullable
    private final FileTaskProgress progress;
    private long countedBytes = 0L;
    private long countedTotal = 0L;

    ProgressCounter(@Nullable FileTaskProgress progress) {
        this.progress = progress;
    }

    synchronized void setPosition(long position) {
        if ((this.progress == null) || (position <= this.countedBytes)) return;
        this.progress.addProcessedBytes(position - this.countedBytes);
        this.countedBytes = position;
    }

    synchronized void setTotal(long total) {
        if ((this.progress == null) || (total <= this.countedTotal)) return;
        this.progress.addTotalBytes(total - this.countedTotal);
        this.countedTotal = total;
    }

}
