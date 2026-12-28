package de.keksuccino.persephone.window;

import com.mojang.blaze3d.platform.NativeImage;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Creates the images of all sizes that systems use for window icons, because the systems themselves scale images badly.
 */
final class IconSizes {

    private static final List<Integer> STANDARD_SIZES = List.of(16, 32, 48, 64, 128, 256);
    /** The biggest size vanilla uses. Some Linux systems can't handle much more. */
    private static final int MAX_SIZE = 256;

    private IconSizes() {
    }

    /**
     * Never scales images up. For every size, it uses the smallest image that is big enough.
     *
     * @return New square images, the biggest one first. The caller has to close them.
     */
    @NotNull
    static List<NativeImage> createAll(@NotNull List<NativeImage> images) {
        TreeMap<Integer, NativeImage> imagesBySize = new TreeMap<>();
        for (NativeImage image : images) {
            imagesBySize.put(Math.max(image.getWidth(), image.getHeight()), image);
        }
        TreeSet<Integer> sizes = new TreeSet<>(imagesBySize.keySet());
        sizes.addAll(STANDARD_SIZES);
        int biggestSize = Math.min(imagesBySize.lastKey(), MAX_SIZE);
        List<NativeImage> icons = new ArrayList<>();
        try {
            for (int size : sizes.headSet(biggestSize, true).descendingSet()) {
                icons.add(createIcon(imagesBySize.ceilingEntry(size).getValue(), size));
            }
        } catch (RuntimeException | Error ex) {
            icons.forEach(NativeImage::close);
            throw ex;
        }
        return icons;
    }

    @NotNull
    private static NativeImage createIcon(@NotNull NativeImage image, int size) {
        double scale = (double)size / Math.max(image.getWidth(), image.getHeight());
        int width = Math.max(1, (int)Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int)Math.round(image.getHeight() * scale));
        NativeImage icon = new NativeImage(size, size, true);
        try (NativeImage scaled = new NativeImage(width, height, false)) {
            if ((width == image.getWidth()) && (height == image.getHeight())) {
                scaled.copyFrom(image);
            } else {
                image.resizeSubRectTo(0, 0, image.getWidth(), image.getHeight(), scaled);
            }
            scaled.copyRect(icon, 0, 0, (size - width) / 2, (size - height) / 2, width, height, false, false);
            return icon;
        } catch (RuntimeException | Error ex) {
            icon.close();
            throw ex;
        }
    }

}
