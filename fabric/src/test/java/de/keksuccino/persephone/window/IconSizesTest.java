package de.keksuccino.persephone.window;

import com.mojang.blaze3d.platform.NativeImage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IconSizesTest {

    private static final int RED = 0xFFFF0000;
    private static final int BLUE = 0xFF0000FF;

    private final List<NativeImage> openImages = new ArrayList<>();

    @AfterEach
    void closeImages() {
        this.openImages.forEach(NativeImage::close);
    }

    @Test
    void bigImagesGetScaledDownToAllStandardSizes() {
        assertEquals(List.of(256, 128, 64, 48, 32, 16), sizes(this.createIcons(this.image(600, 600, RED))));
    }

    @Test
    void smallImagesNeverGetScaledUp() {
        assertEquals(List.of(100, 64, 48, 32, 16), sizes(this.createIcons(this.image(100, 100, RED))));
        assertEquals(List.of(8), sizes(this.createIcons(this.image(8, 8, RED))));
    }

    @Test
    void everySizeUsesTheSmallestImageThatIsBigEnough() {
        List<NativeImage> icons = this.createIcons(this.image(32, 32, BLUE), this.image(128, 128, RED));
        assertEquals(List.of(128, 64, 48, 32, 16), sizes(icons));
        assertEquals(List.of(RED, RED, RED, BLUE, BLUE), icons.stream().map(icon -> icon.getPixel(icon.getWidth() / 2, icon.getHeight() / 2)).toList());
    }

    @Test
    void wideImagesKeepTheirShapeBetweenTransparentBorders() {
        for (NativeImage icon : this.createIcons(this.image(512, 256, RED))) {
            int size = icon.getWidth();
            assertEquals(size, icon.getHeight());
            assertEquals(0, icon.getPixel(size / 2, (size / 4) - 1) >>> 24);
            assertEquals(RED, icon.getPixel(size / 2, size / 4));
            assertEquals(RED, icon.getPixel(size / 2, ((size * 3) / 4) - 1));
            assertEquals(0, icon.getPixel(size / 2, (size * 3) / 4) >>> 24);
        }
    }

    private NativeImage image(int width, int height, int color) {
        NativeImage image = new NativeImage(width, height, false);
        this.openImages.add(image);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setPixel(x, y, color);
            }
        }
        return image;
    }

    private List<NativeImage> createIcons(NativeImage... images) {
        List<NativeImage> icons = IconSizes.createAll(List.of(images));
        this.openImages.addAll(icons);
        return icons;
    }

    private static List<Integer> sizes(List<NativeImage> icons) {
        return icons.stream().map(NativeImage::getWidth).toList();
    }

}
