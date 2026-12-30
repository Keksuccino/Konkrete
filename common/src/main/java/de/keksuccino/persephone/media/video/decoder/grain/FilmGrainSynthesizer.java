package de.keksuccino.persephone.media.video.decoder.grain;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Adds film grain to pictures (film grain synthesis, section 7.18.3 of the AV1 specification). The grain of a film is random noise, which can hardly be compressed. So the encoder can remove it and only
 * describe how it looks, and the decoder adds similar noise at the end. It only changes the pictures that get shown, never the frames that other frames get predicted from.<br><br>
 *
 * That's why the {@link DecodedPicture#frame} doesn't have it yet. Whoever shows a picture calls {@link #prepare} once and then {@link #createRow} for all rows, which get copied to their target right away. So
 * no picture needs a second frame, and the ones that nobody sees cost nothing. The noise only depends on the picture, so it's the same every time.<br><br>
 *
 * Preparing takes about 0.1 ms, and the rows of a picture with 1920x1080 pixels take 1 to 3 ms. That's too long for the render thread of the game.<br>
 * The object can be used for any number of pictures one after another, also from different videos. It only allocates memory if the size or the format changes. Not thread-safe.
 */
public final class FilmGrainSynthesizer {

    /** For the format of the last picture, NULL before the first one. */
    @Nullable
    private PixelFormat format;
    private GrainKernels kernels;
    private PlaneGrain[] planes = new PlaneGrain[0];
    /** Width of the last picture in luma pixels. */
    private int width;

    private byte[] noise = new byte[0];
    private byte[] upperNoise = new byte[0];
    /** The averages of the luma pixels for a row of chroma pixels, if the chroma planes have half the width. Both planes need the same ones. */
    private byte[] averages = new byte[0];
    /** Luma row of the {@link #averages}, -1 for none. */
    private int averagesRow;
    private int[] strengths = new int[0];
    private int[] row = new int[0];

    /**
     * Generates the noise for a picture. Has to get called before {@link #createRow}.
     *
     * @param picture Has to have a {@link DecodedPicture#grain}. The object doesn't keep the picture.
     */
    public void prepare(@NotNull DecodedPicture picture) {
        FilmGrainParams params = picture.grain;
        if (params == null) throw new IllegalArgumentException("The picture has no film grain");
        this.resize(picture.frame.format, picture.width);
        this.averagesRow = -1;
        boolean identityMatrix = picture.colors.matrixCoefficients() == VideoColors.IDENTITY;
        for (int plane = 0; plane < this.planes.length; plane++) this.planes[plane].prepare(params, picture.width, identityMatrix, (plane > 0) ? this.planes[0] : null);
    }

    private void resize(PixelFormat format, int width) {
        boolean sameFormat = format.equals(this.format);
        if (!sameFormat) {
            this.kernels = (format.pixelShift() == 0) ? new ByteGrainKernels() : new ShortGrainKernels(format.bitDepth());
            this.planes = new PlaneGrain[format.numPlanes()];
            for (int plane = 0; plane < this.planes.length; plane++) this.planes[plane] = new PlaneGrain(format, plane);
            this.format = format;
        }
        if (sameFormat && (width == this.width)) return;
        this.width = width;
        int bytes = NoiseRows.getRowBytes(format, width);
        this.noise = new byte[bytes];
        this.upperNoise = new byte[bytes];
        // Whole blocks for one plane are more than the averages need, which are half as long and can get 8 bytes longer
        this.averages = new byte[bytes];
        this.strengths = new int[bytes / 4];
        this.row = new int[bytes / 4];
    }

    /**
     * If the plane of the prepared picture has grain. Otherwise, its pixels are finished already, and copying them is faster than {@link #createRow}, which doesn't work then.
     */
    public boolean hasGrain(int plane) {
        return this.planes[plane].active;
    }

    /**
     * Creates a row of the plane of the prepared picture with its noise. Any order of rows gives the same result, but it's fastest to go from the top to the bottom, and to do both chroma planes together, row by row.
     *
     * @param frame The one of the picture, which must not be released yet.
     * @param plane Has to have grain, see {@link #hasGrain}.
     * @param y Number of the row in the plane.
     * @param bias Gets added to every int of the result, normally 0. With more than 8 bits, every int has two pixels, so {@code (n << 16) | n} adds n to all of them, for formats that GPUs understand.
     * @return The bytes of the row like in the {@link VideoFrame#planes}, four in every int, with the first one in the lowest bits. The array can be longer, and everything behind the row is random. It
     * belongs to this object and gets overwritten by the next call.
     */
    public int @NotNull [] createRow(@NotNull VideoFrame frame, int plane, int y, int bias) {
        PlaneGrain grain = this.planes[plane];
        PixelFormat format = this.format;
        int ints = ((format.planeWidth(plane, this.width) << format.pixelShift()) + 3) >> 2;
        this.createNoise(grain.noise, y, ints);
        byte[] pixels = frame.planes[plane];
        int position = VideoFrame.ORIGIN + (y * frame.strides[plane]);
        byte[] values = frame.planes[0];
        int lumaRow = y << format.shiftY(plane);
        int valuePosition = VideoFrame.ORIGIN + (lumaRow * frame.strides[0]);
        if (format.shiftX(plane) != 0) {
            if (this.averagesRow != lumaRow) this.kernels.average(values, valuePosition, this.averages, this.width);
            this.averagesRow = lumaRow;
            values = this.averages;
            valuePosition = 0;
        }
        if (grain.strength.straight && !grain.mixed) {
            this.kernels.addStraight(grain, values, valuePosition, pixels, position, this.noise, this.row, ints, bias);
            return this.row;
        }
        if (grain.mixed) {
            this.kernels.lookUpMixed(grain, values, valuePosition, pixels, position, this.strengths, ints);
        } else {
            this.kernels.lookUp(grain.strength, values, valuePosition, this.strengths, ints);
        }
        this.kernels.add(grain, this.strengths, pixels, position, this.noise, this.row, ints, bias);
        return this.row;
    }

    private void createNoise(NoiseRows rows, int y, int ints) {
        rows.moveTo(y);
        rows.cut(y, this.noise);
        int upperWeight = rows.getUpperWeight(y);
        if (upperWeight == 0) return;
        rows.cutUpper(y, this.upperNoise);
        // The row isn't needed yet, so it can be the scratch space
        this.kernels.blend(this.upperNoise, upperWeight, this.noise, rows.getLowerWeight(y), this.row, ints);
    }

    /**
     * Writes a plane of the prepared picture as bytes, like they are in the {@link VideoFrame#planes}. Works for all planes, also without grain.
     *
     * @param position Index of the first byte of the plane in the target.
     * @param stride Distance between the starts of two rows in the target, in bytes. Nothing between the rows gets changed.
     */
    public void writePlane(@NotNull DecodedPicture picture, int plane, byte @NotNull [] target, int position, int stride) {
        VideoFrame frame = picture.frame;
        PixelFormat format = frame.format;
        int rowBytes = format.planeWidth(plane, picture.width) << format.pixelShift();
        int height = format.planeHeight(plane, picture.height);
        for (int y = 0; y < height; y++) {
            int start = position + (y * stride);
            if (!this.hasGrain(plane)) {
                System.arraycopy(frame.planes[plane], VideoFrame.ORIGIN + (y * frame.strides[plane]), target, start, rowBytes);
                continue;
            }
            int[] row = this.createRow(frame, plane, y, 0);
            for (int i = 0; i < (rowBytes >> 2); i++) ByteAccess.INTS.set(target, start + (4 * i), row[i]);
            for (int i = rowBytes & -4; i < rowBytes; i++) target[start + i] = (byte) (row[i >> 2] >> (8 * (i & 3)));
        }
    }

}
