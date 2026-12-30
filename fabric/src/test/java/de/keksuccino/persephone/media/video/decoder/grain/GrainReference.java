package de.keksuccino.persephone.media.video.decoder.grain;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;

/**
 * Film grain exactly like section 7.18.3 of the AV1 specification describes it, one sample after the other and without any trick. For checking the real code.
 */
final class GrainReference {

    private final DecodedPicture picture;
    private final PixelFormat format;
    private final FilmGrainParams params;
    private final int bitDepth;
    private final int grainMin;
    private final int grainMax;
    private final int[][][] templates = new int[3][][];
    private final int[][] scalings = new int[3][];
    private final int[][][] noiseImages = new int[3][][];
    private int randomRegister;

    GrainReference(@NotNull DecodedPicture picture) {
        this.picture = picture;
        this.format = picture.frame.format;
        this.params = picture.grain;
        this.bitDepth = this.format.bitDepth();
        this.grainMin = -(1 << (this.bitDepth - 1));
        this.grainMax = -this.grainMin - 1;
        FilmGrainParams params = this.params;
        this.templates[0] = this.generateGrain(0, params.grainSeed, params.numYPoints > 0, params.arCoeffsY);
        this.scalings[0] = createScaling(params.numYPoints, params.pointYValue, params.pointYScaling);
        if (this.format.numPlanes() > 1) {
            boolean fromLuma = params.chromaScalingFromLuma;
            this.templates[1] = this.generateGrain(1, params.grainSeed ^ 0xB524, fromLuma || (params.numCbPoints > 0), params.arCoeffsCb);
            this.templates[2] = this.generateGrain(2, params.grainSeed ^ 0x49D8, fromLuma || (params.numCrPoints > 0), params.arCoeffsCr);
            this.scalings[1] = fromLuma ? this.scalings[0] : createScaling(params.numCbPoints, params.pointCbValue, params.pointCbScaling);
            this.scalings[2] = fromLuma ? this.scalings[0] : createScaling(params.numCrPoints, params.pointCrValue, params.pointCrScaling);
        }
        for (int plane = 0; plane < this.format.numPlanes(); plane++) this.noiseImages[plane] = this.createNoiseImage(plane);
    }

    /** Section 7.18.3.2. */
    private int nextRandom(int bits) {
        int r = this.randomRegister;
        int bit = (r ^ (r >> 1) ^ (r >> 3) ^ (r >> 12)) & 1;
        this.randomRegister = (r >> 1) | (bit << 15);
        return (this.randomRegister >> (16 - bits)) & ((1 << bits) - 1);
    }

    private static int round(int value, int bits) {
        return (bits == 0) ? value : ((value + (1 << (bits - 1))) >> bits);
    }

    private static int clip(int min, int max, int value) {
        return (value < min) ? min : ((value > max) ? max : value);
    }

    /** Section 7.18.3.3. */
    private int[][] generateGrain(int plane, int seed, boolean used, int[] coefficients) {
        int subX = this.format.shiftX(plane);
        int subY = this.format.shiftY(plane);
        int[][] grain = new int[(subY == 0) ? 73 : 38][(subX == 0) ? 82 : 44];
        this.randomRegister = seed;
        for (int[] row : grain) {
            for (int x = 0; x < row.length; x++) row[x] = used ? round(GaussianSequence.VALUES[this.nextRandom(11)], 12 - this.bitDepth + this.params.grainScaleShift) : 0;
        }
        int lag = this.params.arCoeffLag;
        for (int y = 3; y < grain.length; y++) {
            for (int x = 3; x < grain[y].length - 3; x++) {
                int sum = 0;
                int position = 0;
                for (int deltaY = -lag; deltaY <= 0; deltaY++) {
                    for (int deltaX = -lag; (deltaX <= lag) && ((deltaY < 0) || (deltaX < 0)); deltaX++) sum += coefficients[position++] * grain[y + deltaY][x + deltaX];
                }
                if ((plane > 0) && (this.params.numYPoints > 0)) {
                    int luma = 0;
                    for (int i = 0; i <= subY; i++) {
                        for (int j = 0; j <= subX; j++) luma += this.templates[0][((y - 3) << subY) + 3 + i][((x - 3) << subX) + 3 + j];
                    }
                    sum += round(luma, subX + subY) * coefficients[position];
                }
                grain[y][x] = clip(this.grainMin, this.grainMax, grain[y][x] + round(sum, this.params.arCoeffShift));
            }
        }
        return grain;
    }

    /** Section 7.18.3.4. */
    private static int[] createScaling(int count, int[] values, int[] scaling) {
        int[] table = new int[256];
        if (count == 0) return table;
        for (int i = 0; i < values[0]; i++) table[i] = scaling[0];
        for (int i = 0; i < count - 1; i++) {
            int deltaX = values[i + 1] - values[i];
            int delta = (scaling[i + 1] - scaling[i]) * ((65536 + (deltaX >> 1)) / deltaX);
            for (int x = 0; x < deltaX; x++) table[values[i] + x] = scaling[i] + (((x * delta) + 32768) >> 16);
        }
        for (int i = values[count - 1]; i < 256; i++) table[i] = scaling[count - 1];
        return table;
    }

    private int scale(int plane, int value) {
        int[] table = this.scalings[plane];
        int shift = this.bitDepth - 8;
        int x = value >> shift;
        int remainder = value - (x << shift);
        if ((this.bitDepth == 8) || (x == 255)) return table[x];
        return table[x] + round((table[x + 1] - table[x]) * remainder, shift);
    }

    /** The noise stripes and the noise image of section 7.18.3.5. */
    private int[][] createNoiseImage(int plane) {
        int subX = this.format.shiftX(plane);
        int subY = this.format.shiftY(plane);
        int width = this.format.planeWidth(plane, this.picture.width);
        int height = this.format.planeHeight(plane, this.picture.height);
        int[][] image = new int[height][width];
        for (int stripe = 0; (stripe << (5 - subY)) < height; stripe++) {
            int[][] noise = this.createNoiseStripe(plane, stripe, width);
            for (int i = 0; i < (34 >> subY); i++) {
                int y = (stripe << (5 - subY)) + i;
                if (y >= height) break;
                for (int x = 0; x < width; x++) {
                    int sample = noise[i][x];
                    if ((stripe > 0) && (i < (2 >> subY)) && this.params.overlapFlag) sample = this.blend(image[y][x], sample, i, subY);
                    image[y][x] = sample;
                }
            }
        }
        return image;
    }

    private int[][] createNoiseStripe(int plane, int stripe, int width) {
        int subX = this.format.shiftX(plane);
        int subY = this.format.shiftY(plane);
        int[][] noise = new int[34 >> subY][width];
        this.randomRegister = this.params.grainSeed;
        this.randomRegister ^= ((stripe * 37 + 178) & 255) << 8;
        this.randomRegister ^= (stripe * 173 + 105) & 255;
        for (int x = 0; x < (this.picture.width + 1) / 2; x += 16) {
            int random = this.nextRandom(8);
            int offsetX = random >> 4;
            int offsetY = random & 15;
            int planeOffsetX = (subX != 0) ? (6 + offsetX) : (9 + (offsetX * 2));
            int planeOffsetY = (subY != 0) ? (6 + offsetY) : (9 + (offsetY * 2));
            for (int i = 0; i < (34 >> subY); i++) {
                for (int j = 0; j < (34 >> subX); j++) {
                    int column = ((subX != 0) ? x : (x * 2)) + j;
                    if (column >= width) break;
                    int sample = this.templates[plane][planeOffsetY + i][planeOffsetX + j];
                    if ((j < (2 >> subX)) && this.params.overlapFlag && (x > 0)) sample = this.blend(noise[i][column], sample, j, subX);
                    noise[i][column] = sample;
                }
            }
        }
        return noise;
    }

    private int blend(int old, int sample, int position, int subsampling) {
        int oldWeight = (subsampling != 0) ? 23 : ((position == 0) ? 27 : 17);
        int weight = (subsampling != 0) ? 22 : ((position == 0) ? 17 : 27);
        return clip(this.grainMin, this.grainMax, round((old * oldWeight) + (sample * weight), 5));
    }

    /** The end of section 7.18.3.5. */
    int getPixel(int plane, int x, int y) {
        FilmGrainParams params = this.params;
        int pixel = this.picture.frame.getPixel(plane, x, y);
        int extraBits = this.bitDepth - 8;
        int min = params.clipToRestrictedRange ? (16 << extraBits) : 0;
        int max = (256 << extraBits) - 1;
        int value = pixel;
        if (plane == 0) {
            if (params.numYPoints == 0) return pixel;
            if (params.clipToRestrictedRange) max = 235 << extraBits;
        } else {
            if (!params.chromaScalingFromLuma && (((plane == 1) ? params.numCbPoints : params.numCrPoints) == 0)) return pixel;
            if (params.clipToRestrictedRange) max = ((this.picture.colors.matrixCoefficients() == VideoColors.IDENTITY) ? 235 : 240) << extraBits;
            value = this.getLuma(x, y);
            if (!params.chromaScalingFromLuma) {
                int lumaMult = ((plane == 1) ? params.cbLumaMult : params.crLumaMult) - 128;
                int mult = ((plane == 1) ? params.cbMult : params.crMult) - 128;
                int offset = ((plane == 1) ? params.cbOffset : params.crOffset) - 256;
                value = clip(0, (256 << extraBits) - 1, (((value * lumaMult) + (pixel * mult)) >> 6) + (offset * (1 << extraBits)));
            }
        }
        int noise = round(this.scale(plane, value) * this.noiseImages[plane][y][x], params.grainScaling);
        return clip(min, max, pixel + noise);
    }

    private int getLuma(int x, int y) {
        int lumaX = x << this.format.chromaShiftX();
        int lumaY = y << this.format.chromaShiftY();
        int luma = this.picture.frame.getPixel(0, lumaX, lumaY);
        if (this.format.chromaShiftX() == 0) return luma;
        return round(luma + this.picture.frame.getPixel(0, Math.min(lumaX + 1, this.picture.width - 1), lumaY), 1);
    }

}
