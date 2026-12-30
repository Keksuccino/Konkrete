/**
 * Runs the decoders of all codecs on shared threads. Only for the decoders, everything in here can change at any time.<br><br>
 *
 * <b>There are two kinds of threads.</b> Every decoder has one thread that uses it, for example the one of a video player. It reads the headers of the frames and sets up their jobs. All other work
 * happens on the {@link DecoderWorker workers}, the threads of {@link DecoderThreads} that all videos share.<br><br>
 *
 * <b>The way of a frame:</b>
 * <ol>
 *     <li>{@link ThreadedDecoder#submit} calls {@link ThreadedDecoder#decode} of the codec, on the thread that uses the decoder. The codec reads the header, gets a {@link FrameJob} from
 *     {@link ThreadedDecoder#takeJob()} and sets it up. If the frame gets shown, it also creates an {@link OutputPicture}. Then it hands the frame job to the workers with
 *     {@link ThreadedDecoder#startJob}.</li>
 *     <li>A worker without a task asks the decoders for one, and their jobs answer in their {@code pick} methods. A task is only a small part of a frame, like a tile or a row of blocks.</li>
 *     <li>The worker runs the task. If the task needs pixels that another one didn't finish yet, it ends early and gets paused. The worker looks for another task then, and any worker can go on with
 *     the paused one later.</li>
 *     <li>When the last task of the frame is over, the job releases its frames. The decoder uses the same job for a later frame.</li>
 *     <li>{@link ThreadedDecoder#poll()} and {@link ThreadedDecoder#await} turn the output jobs into pictures, in the order of the video.</li>
 * </ol>
 *
 * <b>The rules:</b>
 * <ul>
 *     <li><b>The lock:</b> {@link DecoderThreads#lock} guards which jobs and pictures a decoder has, and which of their tasks wait, run or are done. It's held for picking, finishing and pausing
 *     tasks, but never while a task runs. All videos share it, so code that runs with the lock has to be fast, and must never work on pixels. Tasks can read everything without it that got set before
 *     {@link ThreadedDecoder#startJob} and doesn't change afterwards.</li>
 *     <li><b>Progress:</b> Running tasks tell each other how far they are without the lock, through volatile or atomic values like
 *     {@link de.keksuccino.persephone.media.video.decoder.frame.VideoFrame#finishedRows}. First the pixels have to be complete, then the value gets written, and {@link DecoderThreads#signalWork()}
 *     comes last. Every other order lets threads read unfinished pixels or miss that there is work.</li>
 *     <li><b>No waiting:</b> A task must never wait for another one, because all workers could end up waiting for each other. It has to end and get paused instead. Only a few microseconds are fine,
 *     like in {@link RowProgress#await}.</li>
 *     <li><b>Not too many threads:</b> On most systems, {@link DecoderThreads} only lets as many workers run as the videos need, so a task can wait although there are sleeping threads. Nothing may depend on how many threads work.</li>
 *     <li><b>Background decoders:</b> {@link ThreadedDecoder#setBackground()} makes a decoder give way to all others. {@link DecoderThreads} describes what that means. Their tasks don't have to care about
 *     it, but they should be short, because a real video can have to wait for the one that runs.</li>
 *     <li><b>Errors:</b> A frame that failed counts as finished too, so that nobody waits for it forever. Its pixels are unusable though, and only
 *     {@link de.keksuccino.persephone.media.video.decoder.frame.VideoFrame#failed} tells about that. If a reference frame failed, the frames that use it have to fail too, see
 *     {@link FrameJob#hasFailedReference()}.</li>
 *     <li><b>Full memory:</b> The game can run out of memory at any moment, also because of something completely different. That may only cost frames. So the workers don't allocate anything between two tasks, and everything that a
 *     task without memory used gets thrown away, see {@link FrameJob#isReusable()} and {@link DecoderWorker#forgetTools()}. That's why tasks can let their arrays grow in any order.</li>
 *     <li><b>Frames:</b> Several threads share them, so they have a reference counter. Everything that keeps a frame needs its own reference to it, and has to release that one exactly once. After the
 *     last release, the memory gets used for another frame.</li>
 *     <li><b>Reused objects:</b> Jobs, {@link RowCommands} and the scratch objects of the workers still have the values of an older frame when they get used again. So every value has to get set for
 *     every frame. Everything that points to a frame has to become NULL at the end, otherwise it keeps the memory of the frame alive.</li>
 * </ul>
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.ApiStatus;
