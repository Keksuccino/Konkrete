package de.keksuccino.persephone.rendering.font;

import net.minecraft.client.gui.render.TextureSetup;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * The texture of one page of a {@link GlyphAtlas}. New ones are completely transparent.
 */
interface GlyphTexture {

    /**
     * @param rgba the pixels without gaps between them, in the byte order red, green, blue, alpha. They get copied before this returns.
     */
    void write(@NotNull ByteBuffer rgba, int x, int y, int width, int height);

    @NotNull
    TextureSetup setup();

    /**
     * Everything that already got submitted for the current frame can still use the texture.
     */
    void close();

}
