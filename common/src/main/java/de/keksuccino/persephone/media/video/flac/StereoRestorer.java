package de.keksuccino.persephone.media.video.flac;

import org.jetbrains.annotations.NotNull;

/**
 * Calculates the left and the right channel of frames that store the difference between them (section 4.2). The sides of stereo sound are often similar, so the difference is small and needs fewer bits.
 * It's called side channel and is always left minus right. There are three modes:
 * <ul>
 *     <li>left and side</li>
 *     <li>side and right</li>
 *     <li>mid and side. The mid channel is the average of left and right, rounded down. The lost bit isn't really lost: it's 1 if the difference is odd.</li>
 * </ul>
 */
final class StereoRestorer {

    private StereoRestorer() {
    }

    /**
     * @param mode One of the constants of {@link FrameHeader}.
     * @param first The samples of the first channel in the frame. Gets the left ones.
     * @param second The samples of the second channel in the frame. Gets the right ones.
     */
    static void restore(int mode, int @NotNull [] first, int @NotNull [] second, int blockSize) {
        switch (mode) {
            case FrameHeader.LEFT_SIDE -> restoreRight(first, second, blockSize);
            case FrameHeader.SIDE_RIGHT -> restoreLeft(first, second, blockSize);
            case FrameHeader.MID_SIDE -> restoreBoth(first, second, blockSize);
        }
    }

    private static void restoreRight(int @NotNull [] left, int @NotNull [] side, int blockSize) {
        for (int i = 0; i < blockSize; i++) side[i] = left[i] - side[i];
    }

    private static void restoreLeft(int @NotNull [] side, int @NotNull [] right, int blockSize) {
        for (int i = 0; i < blockSize; i++) side[i] += right[i];
    }

    private static void restoreBoth(int @NotNull [] mid, int @NotNull [] side, int blockSize) {
        for (int i = 0; i < blockSize; i++) {
            int difference = side[i];
            // Half of the difference, rounded up. The mid channel is rounded down, so that's exactly the left side
            int left = mid[i] + (difference >> 1) + (difference & 1);
            mid[i] = left;
            side[i] = left - difference;
        }
    }

    /**
     * The same for samples with 32 bits, where the difference doesn't fit into an int. That's rare, so it's made to be short and not to be fast.
     *
     * @param samples Has the channel that isn't the side channel. Gets the left and the right samples.
     * @param other Which one of both channels that is.
     */
    static void restoreWide(int mode, int @NotNull [] @NotNull [] samples, int other, long @NotNull [] side, int blockSize) {
        for (int i = 0; i < blockSize; i++) {
            long difference = side[i];
            long left = switch (mode) {
                case FrameHeader.LEFT_SIDE -> samples[other][i];
                case FrameHeader.SIDE_RIGHT -> samples[other][i] + difference;
                default -> samples[other][i] + (difference >> 1) + (difference & 1L);
            };
            samples[0][i] = (int) left;
            samples[1][i] = (int) (left - difference);
        }
    }

}
