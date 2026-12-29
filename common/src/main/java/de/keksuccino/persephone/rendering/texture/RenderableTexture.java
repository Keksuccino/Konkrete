package de.keksuccino.persephone.rendering.texture;

import de.keksuccino.persephone.rendering.AspectRatio;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Something that shows up as a texture, like an image, a GIF or a video. Its size and its location can change at any time, for example when it finished loading.
 */
public interface RenderableTexture {

    /** The black and purple checkerboard of vanilla. */
    Identifier MISSING_TEXTURE = MissingTextureAtlasSprite.getLocation();

    /**
     * Returns the location to draw the texture with, or NULL if there is nothing to render, for example because it's still loading.
     *
     * <p><b>Call this in every frame that shows the texture, also while it returns NULL.</b> Animations only go on and videos only keep decoding their pictures while something asks for the
     * texture, so with a location from an earlier frame, they would stand still. Within one frame, only call it once and keep the result, because the next call can already return something
     * else.</p>
     *
     * <p>Only call it in the main thread and never inside of a render pass, because it can upload pixels to the GPU. Screens and the HUD are fine.</p>
     *
     * <p>Own implementations have to return NULL until there is something to render. If a location isn't registered in the texture manager yet, Minecraft searches a file for it and shows the
     * {@link #MISSING_TEXTURE} if there is none.</p>
     */
    @Nullable
    Identifier getTextureLocation();

    /**
     * 0 if the size isn't known yet.
     */
    int getWidth();

    /**
     * 0 if the size isn't known yet.
     */
    int getHeight();

    @NotNull
    default AspectRatio getAspectRatio() {
        return new AspectRatio(this.getWidth(), this.getHeight());
    }

}
