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
 * Finds the images of Markdown texts by what stands between their round brackets. The best way to create one is {@link #caching(Function)}, which also closes the images when they aren't needed
 * anymore.
 *
 * <pre>{@code
 * // Only images of the mod, so ![](icons/cat.png) shows assets/mymod/textures/icons/cat.png
 * private static final MarkdownImageLoader IMAGES = MarkdownImageLoader.caching(source -> ImageTexture.ofResource(Identifier.fromNamespaceAndPath("mymod", "textures/" + source)));
 *
 * renderer.setImageLoader(IMAGES);
 * }</pre>
 *
 * <p>Texts can come from other players and servers, so never use the source as the path of a file without checking it, see {@link de.keksuccino.persephone.file.ConfinedPathResolver}. {@link #DEFAULT}
 * is the wrong loader for such texts.</p>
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
     *     <li>the assets of mods and resource packs, like {@code mymod:textures/gui/cat.png}</li>
     * </ul>
     *
     * <p>{@link PlaceholderFiles} has the rules for files, so texts can load the same ones as placeholders. All images are shared between all texts and get closed when no text shows them anymore.</p>
     *
     * <p><b>Don't use this for texts from other players or servers.</b> Web images load as soon as the text gets rendered, without asking. That shows the IP address of the player to whoever runs the
     * web server, and the link can also lead to devices in the network of the player. Use {@link #NONE}, or an own loader that only allows certain websites, with
     * {@link de.keksuccino.persephone.web.WebRequest#blockLocalAddresses()}.</p>
     */
    MarkdownImageLoader DEFAULT = caching(source -> MarkdownImageSource.parse(source).createTexture(PlaceholderFiles::resolve));

    /**
     * Returns the image for a source. Gets called in the main thread, in every frame for every image of every text that gets rendered, also for the ones that are scrolled out of view. So it has to be
     * fast, should always return the same object for the same image, and has to load it in the background.
     *
     * <p>It must never throw an exception, because that crashes the game. Nothing else closes the textures, so the loader has to do that too. {@link #caching(Function)} takes care of all of this.
     * Only implement this method on your own for textures that already get loaded and closed by something else.</p>
     *
     * @param source What stands between the round brackets, the way it got typed. This can be anything.
     * @return NULL if there is no such image. The text only keeps a small gap for it then, like for images that are still loading.
     */
    @Nullable
    RenderableTexture getImage(@NotNull String source);

    /**
     * Returns a loader that loads every image once and closes the ones that no text showed for 30 seconds. It only loads a few images at the same time and keeps up to
     * {@value MarkdownImageCache#MAX_IMAGES} of them. All others have to wait until there is space. After a resource reload, all images load again.
     *
     * <p><b>Keep the loader in a constant</b> and use it for all renderers. Every call of this method creates a new loader without any images. Doing that in {@code Screen#init()} would load all
     * images again every time the size of the window changes.</p>
     *
     * @param factory Gets called once for every image, until it got closed. This happens in the main thread, so it should only create the builder, which loads the image in the background, and never
     *                read files or wait for something. Can return NULL or throw an exception for images that don't exist or are not allowed.
     */
    @NotNull
    static MarkdownImageLoader caching(@NotNull Function<String, ImageTexture.Builder> factory) {
        return new MarkdownImageCache(factory);
    }

}
