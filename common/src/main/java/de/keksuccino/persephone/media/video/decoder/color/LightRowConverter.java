package de.keksuccino.persephone.media.video.decoder.color;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * For HDR videos and videos with BT.2020 or P3 colors: does all steps of {@link LightMapping}. The shader {@code video.fsh} has the same formulas. The only difference are the tables, because exponents and roots are
 * slow on a CPU.
 */
final class LightRowConverter implements RowConverter {

    /** Values from 0 to 1 have this many steps in {@link #lights}. That's enough to stay far below one step of the result. */
    private static final int LIGHT_STEPS = 1 << 14;
    /** The tables for light have 2 to the power of this many entries every time the light doubles. */
    private static final int INDEX_BITS = 9;
    /** Cuts the bits off a float that don't matter for the index. What stays is the exponent and the first bits behind the point. */
    private static final int INDEX_SHIFT = 23 - INDEX_BITS;
    /** Less light is black. */
    private static final float MIN_LIGHT = 0x1.0p-28F;
    /** No color channel can have more light: PQ goes up to 49 times white, and no matrix increases that by more than a factor of 10. */
    private static final float MAX_LIGHT = 0x1.0p9F;
    private static final int FIRST_INDEX = Float.floatToRawIntBits(MIN_LIGHT) >> INDEX_SHIFT;
    private static final int INDEXES = (Float.floatToRawIntBits(MAX_LIGHT) >> INDEX_SHIFT) - FIRST_INDEX;

    private final float[] matrix;
    /** The light of every value of the video. */
    private final float[] lights = new float[LIGHT_STEPS + 1];
    private final float[] lightMatrix = new float[9];
    private final float gamutEdge;
    /** The value on the screen for all kinds of light, see {@link #getIndex(float)}. */
    private final float[] values = new float[INDEXES];
    /** What a pixel gets multiplied with, for all kinds of light of its brightest channel. Everything that isn't too bright has 1. */
    private final float[] factors = new float[INDEXES];
    /** How much white gets added to a pixel afterwards. */
    private final float[] whites = new float[INDEXES];
    /** What HLG pixels get multiplied with, for all kinds of brightness. NULL for all other videos. */
    private final float @Nullable [] hlgScales;
    private final boolean constantLuminance;

    /**
     * @param matrix See {@link de.keksuccino.persephone.media.video.decoder.YuvMatrix#create}.
     */
    LightRowConverter(@NotNull LightMapping mapping, float @NotNull [] matrix, int maxValue) {
        this.matrix = matrix.clone();
        for (int row = 0; row < 12; row += 4) {
            this.matrix[row] /= maxValue;
            this.matrix[row + 1] /= maxValue * PlaneRows.CHROMA_SCALE;
            this.matrix[row + 2] /= maxValue * PlaneRows.CHROMA_SCALE;
        }
        for (int i = 0; i <= LIGHT_STEPS; i++) this.lights[i] = (float) mapping.toLight(i / (double) LIGHT_STEPS);
        for (int i = 0; i < 9; i++) this.lightMatrix[i] = (float) mapping.lightMatrix[i];
        this.gamutEdge = mapping.gamutEdge;
        this.hlgScales = (mapping.transfer == LightMapping.Transfer.HLG) ? new float[INDEXES] : null;
        this.constantLuminance = mapping.constantLuminance;
        for (int i = 0; i < INDEXES; i++) {
            // The middle of all numbers that belong to the entry
            float light = Float.intBitsToFloat(((FIRST_INDEX + i) << INDEX_SHIFT) + (1 << (INDEX_SHIFT - 1)));
            // The first entry is also for everything that's darker
            double value = (i == 0) ? 0.0D : Math.pow(light, 1.0D / mapping.gamma);
            double factor = (mapping.transfer == LightMapping.Transfer.GAMMA) ? 1.0D : getHighlightFactor(value, mapping.highlightScale);
            double white = (1.0D - factor) * (1.0D - factor);
            this.values[i] = (float) value;
            this.factors[i] = (float) (factor * (1.0D - white));
            this.whites[i] = (float) (value * factor * white);
            if (this.hlgScales != null) this.hlgScales[i] = (float) (LightMapping.HLG_PEAK * Math.pow(light, LightMapping.HLG_EXPONENT));
        }
    }

    private static double getHighlightFactor(double value, double scale) {
        if (value <= LightMapping.KNEE) return 1.0D;
        double x = Math.pow((value - LightMapping.KNEE) / (1.0D - LightMapping.KNEE), 2.0D);
        double result = LightMapping.KNEE + ((1.0D - LightMapping.KNEE) * Math.sqrt(x * (1.0D + (x * scale)) / (1.0D + x)));
        return Math.min(1.0D, result) / value;
    }

    @Override
    public void convert(int @NotNull [] luma, int @NotNull [] u, int @NotNull [] v, int y, int @NotNull [] pixels, int offset, int width) {
        float[] matrix = this.matrix;
        float[] lights = this.lights;
        float[] mix = this.lightMatrix;
        float[] values = this.values;
        int noise = Dithering.getRowStart(y);
        for (int x = 0; x < width; x++) {
            float a = (matrix[0] * luma[x]) + (matrix[1] * u[x]) + (matrix[2] * v[x]) + matrix[3];
            float b = (matrix[4] * luma[x]) + (matrix[5] * u[x]) + (matrix[6] * v[x]) + matrix[7];
            float c = (matrix[8] * luma[x]) + (matrix[9] * u[x]) + (matrix[10] * v[x]) + matrix[11];
            if (this.constantLuminance) {
                a = b + (a * (float) ((a < 0.0F) ? ConstantLuminance.RED_SCALE_LOW : ConstantLuminance.RED_SCALE_HIGH));
                c = b + (c * (float) ((c < 0.0F) ? ConstantLuminance.BLUE_SCALE_LOW : ConstantLuminance.BLUE_SCALE_HIGH));
                b = findGreen(clamp(a), clamp(b), clamp(c));
            }
            a = lights[(int) ((clamp(a) * LIGHT_STEPS) + 0.5F)];
            b = lights[(int) ((clamp(b) * LIGHT_STEPS) + 0.5F)];
            c = lights[(int) ((clamp(c) * LIGHT_STEPS) + 0.5F)];
            float red = (mix[0] * a) + (mix[1] * b) + (mix[2] * c);
            float green = (mix[3] * a) + (mix[4] * b) + (mix[5] * c);
            float blue = (mix[6] * a) + (mix[7] * b) + (mix[8] * c);
            if (this.hlgScales != null) {
                // The weights of the colors of the screen
                float scale = this.hlgScales[getIndex((0.2126F * red) + (0.7152F * green) + (0.0722F * blue))];
                red *= scale;
                green *= scale;
                blue *= scale;
            }
            float brightest = Math.max(red, Math.max(green, blue));
            float edge = Math.max(MIN_LIGHT, brightest) * this.gamutEdge;
            int index = getIndex(brightest);
            float factor = this.factors[index];
            float white = this.whites[index] + ((noise >>> 8) * (0x1.0p-24F / 255.0F));
            red = (values[getIndex(squeeze(red, edge))] * factor) + white;
            green = (values[getIndex(squeeze(green, edge))] * factor) + white;
            blue = (values[getIndex(squeeze(blue, edge))] * factor) + white;
            pixels[offset + x] = 0xFF000000 | (toByte(red) << 16) | (toByte(green) << 8) | toByte(blue);
            noise += Dithering.STEP_X;
        }
    }

    private static float findGreen(float red, float y, float blue) {
        double light = ConstantLuminance.toSceneLight(y) - (ConstantLuminance.RED_WEIGHT * ConstantLuminance.toSceneLight(red)) - (ConstantLuminance.BLUE_WEIGHT * ConstantLuminance.toSceneLight(blue));
        return (float) ConstantLuminance.fromSceneLight(Math.max(0.0D, light / ConstantLuminance.GREEN_WEIGHT));
    }

    /**
     * Brings channels that are below the edge, or even negative, above zero.
     */
    private static float squeeze(float light, float edge) {
        return (light < edge) ? ((edge * edge) / ((2.0F * edge) - light)) : light;
    }

    /**
     * Where the tables have the entry for this light.
     */
    private static int getIndex(float light) {
        // Negative numbers have the highest bit, so they are always below the first index
        return Math.max(0, Math.min(INDEXES - 1, (Float.floatToRawIntBits(light) >> INDEX_SHIFT) - FIRST_INDEX));
    }

    private static float clamp(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    private static int toByte(float value) {
        return Math.min(255, (int) (value * 255.0F));
    }

}
