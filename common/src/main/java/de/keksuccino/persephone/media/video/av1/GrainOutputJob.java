package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.grain.FilmGrainSynthesizer;
import de.keksuccino.persephone.media.video.av1.header.FilmGrainParams;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.job.DecoderWorker;
import de.keksuccino.persephone.media.video.decoder.job.OutputJob;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;

/**
 * A picture with film grain. It waits until its frame is decoded and adds the film grain to a copy of it.
 */
final class GrainOutputJob extends OutputJob {

    private static final int PREPARE = 0;
    private static final int APPLY = 1;
    /** How many rows with a height of 32 pixels a task does. */
    private static final int ROWS_PER_TASK = 4;

    @NotNull
    private final Av1Decoder decoder;
    @NotNull
    private final Av1Frame frame;
    @NotNull
    private final FilmGrainParams grain;
    @NotNull
    private final SequenceHeader sequence;
    @Nullable
    private FilmGrainSynthesizer synthesizer;
    @Nullable
    private Av1Frame grainFrame;
    private boolean preparing;
    private boolean prepared;
    private int nextRow;
    private int runningTasks;
    private boolean failed;
    private boolean cancelled;

    GrainOutputJob(@NotNull Av1Decoder decoder, @NotNull Av1Frame frame, int width, int height, long timestamp, @NotNull VideoColors colors, @NotNull FilmGrainParams grain, @NotNull SequenceHeader sequence) {
        super(decoder, frame, width, height, timestamp, colors);
        this.decoder = decoder;
        this.frame = frame;
        this.grain = grain;
        this.sequence = sequence;
    }

    private int getRows() {
        return (this.height + 31) >> 5;
    }

    @Override
    protected boolean isFailed() {
        return this.failed || super.isFailed();
    }

    @Override
    protected boolean isComplete() {
        if (!super.isComplete()) return false;
        return this.isFailed() || (this.prepared && (this.nextRow >= this.getRows()) && (this.runningTasks == 0));
    }

    @Override
    protected boolean pick(@NotNull DecoderWorker worker) {
        if (!super.isComplete() || this.isFailed()) return false;
        if (!this.prepared) {
            if (this.preparing) return false;
            this.preparing = true;
            this.synthesizer = this.getSynthesizers().pollFirst();
            worker.assign(this, PREPARE, 0);
        } else {
            if (this.nextRow >= this.getRows()) return false;
            worker.assign(this, APPLY, this.nextRow);
            this.nextRow += ROWS_PER_TASK;
        }
        this.runningTasks++;
        return true;
    }

    private ArrayDeque<FilmGrainSynthesizer> getSynthesizers() {
        return this.decoder.getSynthesizers();
    }

    @Override
    protected void runTask(int task, int index) {
        if (task == PREPARE) {
            if (this.synthesizer == null) this.synthesizer = new FilmGrainSynthesizer();
            this.grainFrame = this.decoder.getFramePool().acquireLike(this.frame);
            this.synthesizer.prepare(this.grain, this.sequence.monoChrome, this.sequence.matrixCoefficients == 0);
        } else {
            this.synthesizer.apply(this.frame, this.grainFrame, this.width, this.height, index, Math.min(this.getRows(), index + ROWS_PER_TASK));
        }
    }

    @Override
    protected void finishTask(int task, boolean successful) {
        this.runningTasks--;
        if (!successful) {
            this.failed = true;
        } else if (task == PREPARE) {
            this.prepared = true;
        }
        if (this.cancelled && (this.runningTasks == 0)) this.releaseAll();
    }

    @Override
    @NotNull
    protected DecodedPicture toPicture() {
        Av1Frame grainFrame = this.grainFrame;
        this.grainFrame = null;
        this.releaseSynthesizer();
        this.frame.release();
        return this.createPicture(grainFrame);
    }

    /**
     * Throws the picture away, right now or once its last running task is done.
     */
    @Override
    protected void cancel() {
        this.cancelled = true;
        this.failed = true;
        if (this.runningTasks == 0) this.releaseAll();
    }

    private void releaseAll() {
        this.releaseSynthesizer();
        if (this.grainFrame != null) this.grainFrame.release();
        this.grainFrame = null;
        this.frame.release();
    }

    private void releaseSynthesizer() {
        if (this.synthesizer != null) this.getSynthesizers().addFirst(this.synthesizer);
        this.synthesizer = null;
    }

}
