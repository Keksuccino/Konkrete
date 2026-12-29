package de.keksuccino.persephone.media.video.vp8.header;

import de.keksuccino.persephone.media.video.vp8.Vp8Tables;
import org.jetbrains.annotations.NotNull;

/**
 * The probabilities that stay valid for later frames. Frames can change them in their header. All of them are unsigned bytes.
 */
public final class EntropyProbabilities {

    /** In the order of {@link Vp8Tables#DEFAULT_COEFFICIENT_PROBABILITIES}. */
    public final byte[] coefficients = new byte[Vp8Tables.DEFAULT_COEFFICIENT_PROBABILITIES.length];
    /** In the order of {@link Vp8Tables#DEFAULT_MV_PROBABILITIES}. */
    public final byte[] motionVectors = new byte[Vp8Tables.DEFAULT_MV_PROBABILITIES.length];
    public final byte[] yModes = new byte[Vp8Tables.DEFAULT_Y_MODE_PROBABILITIES.length];
    public final byte[] uvModes = new byte[Vp8Tables.DEFAULT_UV_MODE_PROBABILITIES.length];

    /**
     * Sets the values that key frames start with.
     */
    void setDefaults() {
        this.set(Vp8Tables.DEFAULT_COEFFICIENT_PROBABILITIES, Vp8Tables.DEFAULT_MV_PROBABILITIES, Vp8Tables.DEFAULT_Y_MODE_PROBABILITIES, Vp8Tables.DEFAULT_UV_MODE_PROBABILITIES);
    }

    public void copyFrom(@NotNull EntropyProbabilities other) {
        this.set(other.coefficients, other.motionVectors, other.yModes, other.uvModes);
    }

    private void set(byte[] coefficients, byte[] motionVectors, byte[] yModes, byte[] uvModes) {
        System.arraycopy(coefficients, 0, this.coefficients, 0, coefficients.length);
        System.arraycopy(motionVectors, 0, this.motionVectors, 0, motionVectors.length);
        System.arraycopy(yModes, 0, this.yModes, 0, yModes.length);
        System.arraycopy(uvModes, 0, this.uvModes, 0, uvModes.length);
    }

}
