package de.keksuccino.persephone.system;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.DeviceType;
import org.jetbrains.annotations.NotNull;

/**
 * The graphics card that renders the game. Only exists on the client, and all methods throw an {@link IllegalStateException} if the window doesn't exist yet.
 *
 * @see GraphicsBackend
 */
public final class Gpu {

    private Gpu() {
    }

    /**
     * @return The name of the graphics card, like {@code Apple M4 Pro}.
     */
    @NotNull
    public static String getName() {
        return getDeviceInfo().name();
    }

    @NotNull
    public static String getVendor() {
        return getDeviceInfo().vendorName();
    }

    /**
     * @return The version of OpenGL or Vulkan, followed by what the driver says about itself, like its name and version. Can have multiple lines.
     */
    @NotNull
    public static String getDriver() {
        return getDeviceInfo().driverInfo();
    }

    /**
     * Tells what kind of graphics card this is. <b>Only reliable with Vulkan.</b> OpenGL doesn't have this information, so Minecraft guesses it from the name there, and most graphics cards that
     * aren't from Intel are {@link DeviceType#OTHER}, also dedicated ones.
     *
     * @return {@link DeviceType#INTEGRATED} if it is a part of the CPU, {@link DeviceType#DISCRETE} if it is a dedicated graphics card, {@link DeviceType#VIRTUAL} in virtual machines,
     * {@link DeviceType#CPU} if there is no graphics card and the CPU does its work, or {@link DeviceType#OTHER} if it isn't known.
     */
    @NotNull
    public static DeviceType getType() {
        return getDeviceInfo().type();
    }

    /**
     * @return The highest width and height that a texture can have.
     */
    public static int getMaxTextureSize() {
        return getDeviceInfo().limits().maxTextureSize();
    }

    @NotNull
    private static DeviceInfo getDeviceInfo() {
        return RenderSystem.getDevice().getDeviceInfo();
    }

}
