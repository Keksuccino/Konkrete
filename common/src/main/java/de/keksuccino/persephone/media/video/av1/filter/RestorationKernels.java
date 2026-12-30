package de.keksuccino.persephone.media.video.av1.filter;

import org.jetbrains.annotations.NotNull;

/**
 * The filters of loop restoration. There is one implementation per size of a pixel in the memory. One object per thread, because they have scratch memory.<br><br>
 *
 * Both filters get the unfiltered pixels with {@link RestorationRows#load} and write their results directly into the picture, so they have to load every row before they overwrite it. They may write the pixels
 * behind the unit up to the next multiple of 32. That never hits the next unit, because only the last one of a row can have a width that isn't such a multiple.
 */
interface RestorationKernels {

    /**
     * The Wiener filter (section 7.17.4 of the specification): a symmetric filter with 7 taps, first horizontally and then vertically.
     *
     * @param unit The taps of the unit, in the packed form of {@link RestorationInfo}.
     */
    void wiener(@NotNull RestorationRows rows, long unit);

    /**
     * The self-guided filter (sections 7.17.2 and 7.17.3): mixes every pixel with the averages of the 3x3 and the 5x5 pixels around it. The more these pixels differ from each other, the less it changes.
     *
     * @param set Number of a parameter set of the specification (Sgr_Params), 0 to 15. It has the strengths of both averages. The sets 10 to 13 don't use the 5x5 pixels, and the sets 14 and 15 don't use the
     *            3x3 pixels.
     * @param xqd0 LrSgrXqd[ 0 ], the weight of the 5x5 pixels in 1/128.
     * @param xqd1 LrSgrXqd[ 1 ], the weight of the unfiltered pixel in 1/128. <b>It's not the one of the 3x3 pixels</b>, which get the rest: {@code 128 - xqd0 - xqd1}.
     */
    void selfGuided(@NotNull RestorationRows rows, int set, int xqd0, int xqd1);

}
