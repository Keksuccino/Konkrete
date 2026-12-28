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
     * Where the texture is in the texture manager, or NULL if there is nothing to render, for example because it's still loading.<br>
     * Only call this once per frame and keep the result, because the next call can already return something else.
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
