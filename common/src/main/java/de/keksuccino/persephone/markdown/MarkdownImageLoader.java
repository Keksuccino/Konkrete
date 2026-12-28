package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFiles;
import de.keksuccino.persephone.rendering.texture.ImageTexture;
import de.keksuccino.persephone.rendering.texture.RenderableTexture;
import de.keksuccino.persephone.web.WebLimits;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Function;

/**
 * Finds the images of Markdown texts by what stands between their round brackets.
 *
 * <pre>{@code
 * // Only images of the mod, so ![](icons/cat.png) shows assets/mymod/textures/icons/cat.png
 * renderer.setImageLoader(MarkdownImageLoader.caching(source -> ImageTexture.ofResource(Identifier.fromNamespaceAndPath("mymod", "textures/" + source))));
 * }</pre>
 *
 * <p>Texts can come from other players and servers, so never use the source as the path of a file without checking it, see {@link de.keksuccino.persephone.file.ConfinedPathResolver}.</p>
 */
@FunctionalInterface
public interface MarkdownImageLoader {

    /** Shows no images. */
    MarkdownImageLoader NONE = source -> null;

    /**
     * Loads images from these sources:
     * <ul>
     *     <li>files in the game directory, like {@code config/mymod/cat.png} or {@code /config/mymod/cat.png}</li>
     *     <li>files in the default Minecraft directory, like {@code .minecraft/screenshots/cat.png}</li>
     *     <li>the web, like {@code https://example.com/cat.gif}, with the limits of {@link WebLimits#IMAGE}</li>
     *     <li>the mod and resource packs, like {@code mymod:textures/gui/cat.png}</li>
     * </ul>
     *
     * <p>{@link PlaceholderFiles} has the rules for files, so texts can load the same ones as placeholders. All images are shared between all texts and get closed when no text shows them anymore.</p>
     */
    MarkdownImageLoader DEFAULT = caching(source -> MarkdownImageSource.parse(source).createTexture(PlaceholderFiles::resolve));

    /**
     * Gets called in the main thread, in every frame for every image of every text that gets rendered. So it has to be fast, should always return the same object for the same image, and has to load it
     * in the background.
     *
     * @return NULL if there is no such image. The text only keeps a small gap for it then, like for images that are still loading.
     */
    @Nullable
    RenderableTexture getImage(@NotNull String source);

    /**
     * Returns a loader that loads every image once and closes the ones that didn't get shown for a while. It only loads a few images at the same time and keeps up to {@value MarkdownImageCache#MAX_IMAGES} of them.
     *
     * @param factory Gets called once for every image, until it got closed. Can return NULL or throw an exception for images that don't exist or are not allowed.
     */
    @NotNull
    static MarkdownImageLoader caching(@NotNull Function<String, ImageTexture.Builder> factory) {
        return new MarkdownImageCache(factory);
    }

}
