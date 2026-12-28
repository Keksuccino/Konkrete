package de.keksuccino.persephone.system;

import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.NotNull;

/**
 * What Minecraft uses to talk to the GPU. Only exists on the client.
 *
 * <p>The player can choose one in the video settings, but the game takes the other one if it doesn't work, so always use {@link #current()} instead of the option.</p>
 */
public enum GraphicsBackend {

    OPENGL,
    VULKAN,
    /** Something that a mod added. */
    OTHER;

    /**
     * Never changes while the game runs.
     *
     * @throws IllegalStateException if the window doesn't exist yet
     */
    @NotNull
    public static GraphicsBackend current() {
        return byName(RenderSystem.getDevice().getDeviceInfo().backendName());
    }

    public static boolean isOpenGL() {
        return current() == OPENGL;
    }

    public static boolean isVulkan() {
        return current() == VULKAN;
    }

    @NotNull
    static GraphicsBackend byName(@NotNull String name) {
        return switch (name) {
            case "OpenGL" -> OPENGL;
            case "Vulkan" -> VULKAN;
            default -> OTHER;
        };
    }

}
