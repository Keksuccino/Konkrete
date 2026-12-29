package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;

/**
 * Where a sample of a track is.
 *
 * @param sample Number of the sample in the header of the file, starting with 0. Only matters if the header describes it. All samples of the movie fragments are behind the ones in the header.
 * @param fragment Position of the movie fragment with the sample, or {@link #NO_FRAGMENT} if the header describes it.
 * @param fragmentTime When the first sample of the track in this fragment gets decoded, in ticks of the track. Only matters if the fragment itself doesn't tell it.
 * @param index See {@link FragmentReader#getIndex()}.
 */
record SamplePosition(int sample, long fragment, long fragmentTime, int index) {

    static final long NO_FRAGMENT = -1;

    @NotNull
    static SamplePosition inHeader(int sample) {
        return new SamplePosition(sample, NO_FRAGMENT, 0, 0);
    }

    @NotNull
    static SamplePosition inFragment(long fragment, long fragmentTime, int index) {
        return new SamplePosition(0, fragment, fragmentTime, index);
    }

    boolean isInHeader() {
        return this.fragment == NO_FRAGMENT;
    }

}
