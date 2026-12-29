package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.system.GraphicsBackend;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

/**
 * Small helpers for the graphics backend and the texture manager of Minecraft.
 */
@SuppressWarnings("unused")
public class RenderUtils {

	/**
	 * Returns whether Minecraft's currently initialized render device is using Vulkan.
	 *
	 * @return {@code true} if the active render backend is Vulkan, otherwise {@code false}
	 * @throws IllegalStateException if called before Minecraft has initialized the render device
	 */
	public static boolean isVulkanActive() {
		return GraphicsBackend.isVulkan();
	}

    /**
     * Registers a texture provider in Minecraft's {@link TextureManager}, so everything that draws textures by their {@link Identifier} can use it. Only call this in the main thread.<br><br>
     *
     * Use a new location for every texture. A texture that already is at the location gets released right away, but the current frame can still want to draw it, which leads to glitches.<br>
     * The texture stays registered until the game closes. If it isn't needed that long, remove it with
     * {@link de.keksuccino.persephone.rendering.texture.TextureReleaser#release(Identifier, AutoCloseable...)}.<br><br>
     *
     * The {@link TextureManager} calls {@link TextureProvider#releaseTexture} when the location gets replaced or released.
     * An {@link ExternalTextureProvider} never releases its texture, so whoever created the wrapped texture has to close it.
     *
     * @param location with the namespace of your mod, like {@code mymod:my_texture}. Without one, it's in the namespace {@code persephone}, where textures of different mods can replace each other.
     * @return the location the provider got registered at
     */
	@NotNull
	public static Identifier register(@NotNull String location, @NotNull TextureProvider<?, ?> provider) {
		Objects.requireNonNull(location);
		Objects.requireNonNull(provider);
        Identifier loc = location.contains(":") ? Identifier.parse(location) : Identifier.fromNamespaceAndPath("persephone", location);
		Minecraft.getInstance().getTextureManager().registerProvider(loc, provider);
		return loc;
	}

}
