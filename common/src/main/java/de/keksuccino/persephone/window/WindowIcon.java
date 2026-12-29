package de.keksuccino.persephone.window;

import ca.weblite.objc.Client;
import ca.weblite.objc.Proxy;
import com.mojang.blaze3d.platform.IconSet;
import com.mojang.blaze3d.platform.MacosUtil;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinWindow;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLSurface;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_Surface;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * The icon of the game window, which also is the one in the taskbar, or in the Dock of macOS.
 *
 * <pre>{@code
 * // In the client initializer of the mod. Runs every time the resources got loaded, so resource packs can change the icon.
 * ClientHooks.RELOAD_FINISH.register(() -> {
 *     try {
 *         WindowIcon.setFromResources(Identifier.fromNamespaceAndPath("mymod", "textures/icon.png"));
 *     } catch (IOException ex) {
 *         LOGGER.error("Failed to set the window icon!", ex);
 *     }
 * });
 * }</pre>
 *
 * <p><b>Never set the icon directly in the initializer of a mod</b>, because there is no window at that time, so the game would crash. Resources can only get used after the first
 * {@link de.keksuccino.persephone.lifecycle.ClientHooks#RELOAD_FINISH}.</p>
 *
 * <p>One PNG image of any size is enough, 256x256 is the best one. All smaller sizes that the system needs get created from it. Small icons look better if they were made for their size,
 * so it's possible to set images for multiple sizes. Images that aren't square get transparent borders.</p>
 *
 * <p>There also can be one {@code .icns} file next to the images. macOS then only uses that file, all other systems ignore it.</p>
 *
 * <p>There is only one icon, so if multiple mods set one, the last one wins. All methods have to get called in the main thread. If one fails, the icon stays the way it is.</p>
 */
public final class WindowIcon {

    private static final byte[] ICNS_HEADER = "icns".getBytes(StandardCharsets.US_ASCII);

    private WindowIcon() {
    }

    /**
     * Sets the icon from image files on the drive.
     *
     * @param files PNG images of different sizes, one is enough. Can also contain an {@code .icns} file for macOS, but other systems still need at least one PNG image.
     * @throws IOException If a file doesn't exist or can't get read. The icon stays the way it is then.
     */
    public static void setFromFiles(@NotNull Path... files) throws IOException {
        List<IoSupplier<InputStream>> sources = new ArrayList<>(files.length);
        for (Path file : files) {
            sources.add(IoSupplier.create(file));
        }
        setFromStreams(sources);
    }

    /**
     * Sets the icon from images in the resources of mods and resource packs. Only works after the resources got loaded for the first time, see
     * {@link de.keksuccino.persephone.lifecycle.ClientHooks#RELOAD_FINISH}. The icon doesn't change on its own if they get loaded again.
     *
     * @param resources PNG images of different sizes with their full path, like {@code textures/icon.png}. One is enough. Can also contain an {@code .icns} file for macOS, but other systems still
     *                  need at least one PNG image.
     * @throws IOException If a resource doesn't exist or can't get read. The icon stays the way it is then.
     */
    public static void setFromResources(@NotNull Identifier... resources) throws IOException {
        ResourceManager resourceManager = Minecraft.getInstance().getResourceManager();
        List<IoSupplier<InputStream>> sources = new ArrayList<>(resources.length);
        for (Identifier resource : resources) {
            sources.add(() -> resourceManager.open(resource));
        }
        setFromStreams(sources);
    }

    /**
     * Sets the icon from images that come from anywhere else. The streams get opened, read and closed before this returns.
     *
     * @param sources PNG images of different sizes, one is enough. Can also contain an {@code .icns} file for macOS, but other systems still need at least one PNG image.
     * @throws IOException If an image can't get read. The icon stays the way it is then.
     */
    public static void setFromStreams(@NotNull List<IoSupplier<InputStream>> sources) throws IOException {
        RenderSystem.assertOnRenderThread();
        List<NativeImage> images = new ArrayList<>(sources.size());
        try {
            for (IoSupplier<InputStream> source : sources) {
                byte[] data;
                try (InputStream in = source.get()) {
                    data = in.readAllBytes();
                }
                if (!isIcns(data)) {
                    images.add(NativeImage.read(data));
                } else if (MacosUtil.IS_MACOS) {
                    setIcns(data);
                    return;
                }
            }
            setFromImages(images);
        } finally {
            images.forEach(NativeImage::close);
        }
    }

    /**
     * Sets the icon from images that are already loaded.
     *
     * @param images Images of different sizes, at least one. They stay open and can get closed right after this.
     * @throws IOException If the list is empty or the system refuses the icon. It stays the way it is then.
     */
    public static void setFromImages(@NotNull List<NativeImage> images) throws IOException {
        RenderSystem.assertOnRenderThread();
        if (images.isEmpty()) throw new IOException("There is no image for the window icon that works on this system!");
        List<NativeImage> icons = IconSizes.createAll(images);
        try {
            setIcons(icons);
        } finally {
            icons.forEach(NativeImage::close);
        }
    }

    /**
     * Goes back to the icon of vanilla.
     */
    public static void reset() throws IOException {
        RenderSystem.assertOnRenderThread();
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.getWindow().setIcon(minecraft.getVanillaPackResources().fullResources(), SharedConstants.getCurrentVersion().stable() ? IconSet.RELEASE : IconSet.SNAPSHOT);
    }

    /**
     * SDL takes the first image as the actual icon, and all other ones as versions of it for other sizes. The surfaces only point to the pixels of the images, so these have to stay open until the icon is set.
     */
    private static void setIcons(@NotNull List<NativeImage> icons) throws IOException {
        SDL_Surface mainSurface = createSurface(icons.getFirst());
        try {
            for (NativeImage icon : icons.subList(1, icons.size())) {
                SDL_Surface surface = createSurface(icon);
                try {
                    if (!SDLSurface.SDL_AddSurfaceAlternateImage(mainSurface, surface)) throw new IOException("Failed to add a size to the window icon: " + SDLError.SDL_GetError());
                } finally {
                    // The main surface keeps its own reference
                    SDLSurface.SDL_DestroySurface(surface);
                }
            }
            if (!SDLVideo.SDL_SetWindowIcon(Minecraft.getInstance().getWindow().handle(), mainSurface)) throw new IOException("Failed to set the window icon: " + SDLError.SDL_GetError());
        } finally {
            SDLSurface.SDL_DestroySurface(mainSurface);
        }
    }

    @NotNull
    private static SDL_Surface createSurface(@NotNull NativeImage image) throws IOException {
        SDL_Surface surface = AccessorMixinWindow.invoke_createIconSurface_Persephone(image);
        if (surface == null) throw new IOException("Failed to read an image for the window icon: " + SDLError.SDL_GetError());
        return surface;
    }

    private static boolean isIcns(byte @NotNull [] data) {
        return (data.length >= ICNS_HEADER.length) && Arrays.equals(data, 0, ICNS_HEADER.length, ICNS_HEADER, 0, ICNS_HEADER.length);
    }

    /**
     * SDL only knows pixels, so macOS has to read these files itself.
     */
    private static void setIcns(byte @NotNull [] data) throws IOException {
        Client objc = Client.getInstance();
        Proxy nsData = objc.sendProxy("NSData", "alloc").sendProxy("initWithBase64EncodedString:options:", Base64.getEncoder().encodeToString(data), 0L);
        try {
            Proxy image = objc.sendProxy("NSImage", "alloc").sendProxy("initWithData:", nsData);
            // Without this check, macOS would remove the current icon
            if (image == null) throw new IOException("macOS can't read the .icns file of the window icon!");
            try {
                objc.sendProxy("NSApplication", "sharedApplication").send("setApplicationIconImage:", image);
            } finally {
                image.send("release");
            }
        } finally {
            nsData.send("release");
        }
    }

}
