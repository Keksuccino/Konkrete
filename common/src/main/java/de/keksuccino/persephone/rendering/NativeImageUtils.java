package de.keksuccino.persephone.rendering;

import com.mojang.blaze3d.platform.NativeImage;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinNativeImage;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.stb.STBImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.Channels;

public final class NativeImageUtils {

    private NativeImageUtils() {
    }

    /**
     * Converts the image to a PNG file. {@link NativeImage#writeToFile} does the same, but only for files on the disk.
     */
    public static byte @NotNull [] toPng(@NotNull NativeImage image) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (!((AccessorMixinNativeImage)(Object)image).invoke_writeToChannel_Persephone(Channels.newChannel(output))) {
            throw new IOException("Couldn't convert the image to PNG: " + STBImage.stbi_failure_reason());
        }
        return output.toByteArray();
    }

}
