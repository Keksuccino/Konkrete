package de.keksuccino.persephone.media.video.decoder.color;

/**
 * Videos with constant luminance calculate Y from linear light, and not from the values that get stored ({@link de.keksuccino.persephone.media.video.container.ColorInfo#MATRIX_BT_2020_CONSTANT}, equations 66 to 75 of ITU-T H.273). So no matrix can turn them into RGB. They need this:
 * <ol>
 *     <li>{@code red = y + v * (v < 0 ? RED_SCALE_LOW : RED_SCALE_HIGH)}, and the same with U for blue. Y is from 0 to 1, U and V from -0.5 to 0.5.</li>
 *     <li>The light of red, blue and Y with {@link #toSceneLight(double)}, and then {@code green = (y - RED_WEIGHT * red - BLUE_WEIGHT * blue) / GREEN_WEIGHT}, still as light.</li>
 *     <li>{@link #fromSceneLight(double)} turns green into a normal value, like the other two.</li>
 * </ol>
 */
public final class ConstantLuminance {

    // Transfer characteristics 1, 6, 14 and 15
    private static final double ALPHA = 1.099296826809442D;
    private static final double BETA = 0.018053968510807D;

    // How much every color adds to the brightness
    public static final double RED_WEIGHT = 0.2627D;
    public static final double BLUE_WEIGHT = 0.0593D;
    public static final double GREEN_WEIGHT = 1.0D - RED_WEIGHT - BLUE_WEIGHT;

    // Equations 72 to 75, for a range of -0.5 to 0.5
    public static final double RED_SCALE_LOW = 2.0D * fromSceneLight(1.0D - RED_WEIGHT);
    public static final double RED_SCALE_HIGH = 2.0D * (1.0D - fromSceneLight(RED_WEIGHT));
    public static final double BLUE_SCALE_LOW = 2.0D * fromSceneLight(1.0D - BLUE_WEIGHT);
    public static final double BLUE_SCALE_HIGH = 2.0D * (1.0D - fromSceneLight(BLUE_WEIGHT));

    private ConstantLuminance() {
    }

    /**
     * The light in front of the camera for a stored value.
     */
    static double toSceneLight(double value) {
        return (value < (4.5D * BETA)) ? (value / 4.5D) : Math.pow((value + ALPHA - 1.0D) / ALPHA, 1.0D / 0.45D);
    }

    /**
     * The opposite of {@link #toSceneLight(double)}.
     */
    static double fromSceneLight(double light) {
        return (light < BETA) ? (light * 4.5D) : ((ALPHA * Math.pow(light, 0.45D)) - (ALPHA - 1.0D));
    }

}
