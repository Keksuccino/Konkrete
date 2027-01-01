package de.keksuccino.persephone.hud.file;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * An entry in a HUD file. It's one part, or many parts if it has {@code one_per}.
 *
 * @param modId the mod that the file describes
 * @param key the second half of the ID. Has a {@code *} if there are many parts.
 * @param methods everything that gets drawn while one of these runs belongs to the part
 * @param layers the same for the IDs of HUD layers
 * @param name a translation key or a text, or NULL
 * @param nameSource gets the name from the object that gets drawn, or NULL
 * @param onePer tells which of the many parts gets drawn. NULL if there is only one.
 * @param parent the ID of the part that this one belongs to, or NULL
 * @param replaces the ID of the part that this one is a new version of, or NULL
 * @param oldIds the IDs that the part had in older versions
 */
@ApiStatus.Internal
public record HudFilePart(@NotNull String modId, @NotNull String key, @NotNull List<MethodReference> methods, @NotNull List<String> layers, @Nullable String name, @Nullable ObjectExpression nameSource, @Nullable ObjectExpression onePer, @Nullable String parent, @Nullable String replaces, @NotNull List<String> oldIds) {

    static final String PLACEHOLDER = "*";

    @NotNull
    HudFilePart withMethods(@NotNull List<MethodReference> methods) {
        return new HudFilePart(this.modId, this.key, List.copyOf(methods), this.layers, this.name, this.nameSource, this.onePer, this.parent, this.replaces, this.oldIds);
    }

    /**
     * Returns the ID of the part.
     *
     * @param value what {@link #onePer()} returned, or NULL if there is only one part
     */
    @NotNull
    public String createId(@Nullable String value) {
        if (value == null) return this.modId + ":" + this.key;
        // The value can be an ID itself. Its namespace is almost always the mod, which the ID of the part already has.
        String name = value.startsWith(this.modId + ":") ? value.substring(this.modId.length() + 1) : value.replace(':', '/');
        return this.modId + ":" + this.key.replace(PLACEHOLDER, name);
    }

    /**
     * True if this is one of the many parts of an entry with {@code one_per}.
     */
    public boolean canCreate(@NotNull String partId) {
        int placeholder = this.key.indexOf(PLACEHOLDER);
        if ((this.onePer == null) || (placeholder < 0)) return false;
        String start = this.modId + ":" + this.key.substring(0, placeholder);
        String end = this.key.substring(placeholder + PLACEHOLDER.length());
        return (partId.length() > (start.length() + end.length())) && partId.startsWith(start) && partId.endsWith(end);
    }

}
