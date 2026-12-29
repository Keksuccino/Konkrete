package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.system.GraphicsBackend;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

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
	 * Registers a texture provider at the given location of Minecraft's {@link TextureManager}, replacing and releasing the old one.<br>
	 * Locations without namespace use the {@code persephone} namespace.<br><br>
	 *
	 * The {@link TextureManager} calls {@link TextureProvider#releaseTexture} when the location gets replaced or released.
	 * An {@link ExternalTextureProvider} never releases its texture, so whoever created the wrapped texture has to close it.
	 *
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
