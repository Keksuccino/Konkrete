package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.NativeImage;
import de.keksuccino.persephone.event.client.GameEvents;
import net.minecraft.client.Screenshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import java.io.File;

@Mixin(Screenshot.class)
public class MixinScreenshot {

    // Vanilla saves the file in a lambda. Its name comes from the compiler and can change with every version, so this looks in all methods. Only that lambda calls this method, and it throws an exception if it couldn't save the file.
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/NativeImage;writeToFile(Ljava/io/File;)V"))
    private static void wrap_writeToFile_Persephone(NativeImage image, File file, Operation<Void> original) {
        original.call(image, file);
        GameEvents.onScreenshotSaved(file);
    }

}
