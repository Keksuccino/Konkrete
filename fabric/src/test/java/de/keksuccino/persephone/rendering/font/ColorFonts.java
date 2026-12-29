package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.file.woff2.Woff2Reader;
import de.keksuccino.persephone.media.subtitle.font.FontBuilder;
import org.jetbrains.annotations.NotNull;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.bytes;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.concat;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.ints;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.shorts;

/**
 * Makes fonts with colored glyphs. Most of them are tiny and have images instead of outlines: the letter A is glyph {@value #GLYPH}, which is a red box, twice as wide as high. It's a tenth of the text size away from the start. The heart U+2764 has no image.
 */
final class ColorFonts {

    static final int GLYPH = 1;

    private ColorFonts() {
    }

    /** Creates a PNG file with the red box, as wide as the text size. */
    @NotNull
    static byte[] image(int textSize) throws IOException {
        BufferedImage image = new BufferedImage(textSize, textSize / 2, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < (image.getWidth() * image.getHeight()); i++) {
            image.setRGB(i % image.getWidth(), i / image.getWidth(), 0xFFFF0000);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @NotNull
    private static FontBuilder builder() {
        return new FontBuilder().names("Images", "Images", "Images").characters(3, 1, FontBuilder.segments('A', 'A', GLYPH - 'A', 0, 0x2764, 0x2764, 3 - 0x2764, 0)).table("glyf", null).table("loca", null);
    }

    /**
     * Creates a font with images in the tables CBLC and CBDT, like older versions of Noto Color Emoji.
     *
     * @param indexFormat how the list of glyphs looks, from 1 to 5
     * @param imageFormat where the size of an image is, from 17 to 19. With 19, it's in the list of glyphs, which only works for the lists 2 and 5.
     * @param textSizes the text sizes in pixels that have an image
     */
    @NotNull
    static byte[] cbdt(int indexFormat, int imageFormat, @NotNull int... textSizes) throws IOException {
        byte[] sizes = concat(ints(0x30000, textSizes.length));
        byte[] lists = new byte[0];
        byte[] images = ints(0x30000);
        for (int textSize : textSizes) {
            byte[] metrics = bytes(textSize / 2, textSize, textSize / 10, 0, 0, 0, 0, 0);
            byte[] image = image(textSize);
            byte[] glyph = concat((imageFormat == 19) ? new byte[0] : Arrays.copyOf(metrics, (imageFormat == 17) ? 5 : 8), ints(image.length), image);
            byte[] list = switch (indexFormat) {
                case 1 -> ints(0, glyph.length);
                case 2 -> concat(ints(glyph.length), metrics);
                case 3 -> shorts(0, glyph.length);
                case 4 -> concat(ints(1), shorts(GLYPH, 0, 0, glyph.length));
                default -> concat(ints(glyph.length), metrics, ints(1), shorts(GLYPH));
            };
            int listStart = 8 + (textSizes.length * 48) + lists.length;
            sizes = concat(sizes, ints(listStart, 0, 1, 0), new byte[24], shorts(GLYPH, GLYPH), bytes(textSize, textSize, 32, 1));
            lists = concat(lists, shorts(GLYPH, GLYPH), ints(8), shorts(indexFormat, imageFormat), ints(images.length), list);
            images = concat(images, glyph);
        }
        return builder().table("CBLC", concat(sizes, lists)).table("CBDT", images).build();
    }

    /**
     * Creates a font with images in the table sbix, like Apple Color Emoji. Glyph 2 has no image of its own, and points to the one of glyph {@value #GLYPH}.
     *
     * @param textSizes the text sizes in pixels that have an image
     */
    @NotNull
    static byte[] sbix(@NotNull int... textSizes) throws IOException {
        byte[] offsets = new byte[0];
        byte[] strikes = new byte[0];
        for (int textSize : textSizes) {
            byte[] image = concat(shorts(textSize / 10, 0), ints(OpenTypeTables.tag("png ")), image(textSize));
            byte[] duplicate = concat(shorts(0, 0), ints(OpenTypeTables.tag("dupe")), shorts(GLYPH));
            int start = 4 + (5 * 4);
            int end = start + image.length;
            offsets = concat(offsets, ints(8 + (textSizes.length * 4) + strikes.length));
            strikes = concat(strikes, shorts(textSize, 72), ints(start, start, end, end + duplicate.length, end + duplicate.length), image, duplicate);
        }
        return builder().table("sbix", concat(shorts(1, 0), ints(textSizes.length), offsets, strikes)).build();
    }

    /**
     * Noto Sans, but the asterisk is a red X. All other glyphs are normal ones.
     */
    @NotNull
    static byte[] textWithColoredAsterisk() throws IOException {
        byte[] file;
        try (InputStream in = TestFonts.open(TestFonts.BASE)) {
            file = Woff2Reader.readFont(in);
        }
        LoadedFace face = LoadedFace.read(new ByteArrayInputStream(file));
        FontBuilder builder = new FontBuilder();
        builder.getTables().clear();
        ByteBuffer data = ByteBuffer.wrap(file);
        for (int entry = 12; entry < (12 + (data.getShort(4) * 16)); entry += 16) {
            builder.table(new String(file, entry, 4, StandardCharsets.US_ASCII), Arrays.copyOfRange(file, data.getInt(entry + 8), data.getInt(entry + 8) + data.getInt(entry + 12)));
        }
        builder.table("COLR", concat(shorts(0, 1), ints(14, 20), shorts(1, face.glyphOf('*'), 0, 1, face.glyphOf('X'), 0)));
        return builder.table("CPAL", concat(shorts(0, 1, 1, 1), ints(14), shorts(0), bytes(0, 0, 0xFF, 0xFF))).build();
    }

}
