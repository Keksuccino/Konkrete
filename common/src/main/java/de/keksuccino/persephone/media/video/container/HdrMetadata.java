package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;

/**
 * How bright an HDR video gets, in cd/m² (also called nits). A normal screen shows white with 100 to 300 of them.<br>
 * Many videos don't have these values, or wrong ones, so they are only good for fine-tuning.
 *
 * @param displayPeak The brightest white of the screen that the video got made with (SMPTE ST 2086), 0 if nobody knows it.
 * @param contentPeak The brightest pixel of the whole video (MaxCLL of CTA-861.3), 0 if nobody knows it.
 */
public record HdrMetadata(float displayPeak, float contentPeak) {

    /** For videos that don't tell anything. */
    public static final HdrMetadata UNKNOWN = new HdrMetadata(0.0F, 0.0F);

    /**
     * Replaces the unknown values with the ones of another source.
     */
    @NotNull
    public HdrMetadata withMissingFrom(@NotNull HdrMetadata other) {
        return new HdrMetadata((this.displayPeak > 0.0F) ? this.displayPeak : other.displayPeak, (this.contentPeak > 0.0F) ? this.contentPeak : other.contentPeak);
    }

}
