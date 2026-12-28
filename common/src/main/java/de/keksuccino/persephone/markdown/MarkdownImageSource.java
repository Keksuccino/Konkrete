package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.media.image.ImageSource;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFileCache;
import de.keksuccino.persephone.rendering.texture.ImageTexture;
import de.keksuccino.persephone.web.WebLimits;
import de.keksuccino.persephone.web.WebRequest;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;

/**
 * Where an image of a Markdown text comes from, which is what stands between its round brackets.
 *
 * @param location The link, the location in the resource packs, or the path of the file.
 */
record MarkdownImageSource(@NotNull Type type, @NotNull String location) {

    /**
     * Everything that is neither a web link nor a location like {@code mymod:textures/cat.png} is the path of a file.
     */
    @NotNull
    static MarkdownImageSource parse(@NotNull String source) {
        String location = source.trim();
        String lowerCase = location.toLowerCase(Locale.ROOT);
        if (lowerCase.startsWith("https://") || lowerCase.startsWith("http://")) return new MarkdownImageSource(Type.WEB, location);
        boolean resource = location.contains(":") && (Identifier.tryParse(location) != null);
        return new MarkdownImageSource(resource ? Type.RESOURCE : Type.FILE, location);
    }

    /**
     * @param pathResolver Decides which files are allowed.
     * @return NULL if there can't be an image at this location.
     */
    @Nullable
    ImageTexture.Builder createTexture(@NotNull PlaceholderFileCache.PathResolver pathResolver) {
        if (this.location.isEmpty()) return null;
        return switch (this.type) {
            case WEB -> ImageTexture.ofRequest(WebRequest.get(this.location).limits(WebLimits.IMAGE));
            case RESOURCE -> createResourceTexture(this.location);
            // Resolving the path reads from the drive, so it happens in the thread that loads the image. Links can change at any time, so the check has to come right before opening the file.
            case FILE -> ImageTexture.ofSource(this.location, () -> ImageSource.open(pathResolver.resolve(this.location).revalidate()));
        };
    }

    @Nullable
    private static ImageTexture.Builder createResourceTexture(@NotNull String source) {
        Identifier location = Identifier.tryParse(source);
        if ((location == null) || location.getPath().isEmpty() || location.getPath().startsWith("/") || location.getPath().contains("//") || location.getPath().contains("..")) return null;
        return ImageTexture.ofResource(location);
    }

    enum Type {

        WEB,
        /** From the mod or a resource pack. */
        RESOURCE,
        FILE

    }

}
