package de.keksuccino.persephone.mixin.mixins.common.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.platform.cursor.CursorType;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.sdl.SDL_Surface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Window.class)
public interface AccessorMixinWindow {

    @Accessor("guiScaledWidth") void set_guiScaledWidth_Persephone(int width);

    @Accessor("guiScaledHeight") void set_guiScaledHeight_Persephone(int height);

    @Accessor("fullscreen") boolean get_fullscreen_Persephone();

    @Accessor("windowedWidth") int get_windowedWidth_Persephone();

    @Accessor("windowedHeight") int get_windowedHeight_Persephone();

    @Accessor("windowedX") void set_windowedX_Persephone(int x);

    @Accessor("windowedY") void set_windowedY_Persephone(int y);

    @Accessor("currentCursor") CursorType get_currentCursor_Persephone();

    @Invoker("setWindowedSize")
    void invoke_setWindowedSize_Persephone(int width, int height);

    @Invoker("createIconSurface")
    @Nullable
    static SDL_Surface invoke_createIconSurface_Persephone(NativeImage image) {
        throw new AssertionError();
    }

}
