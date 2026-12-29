package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.Parameter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Something that people pick from a list and configure with parameters, like a placeholder. Everything that is one of these describes itself the same way, so user interfaces can show all of them the same way too.
 *
 * <p>All names and descriptions are plain text in the current language and without formatting codes. Get them again every time instead of keeping them, so they follow the language of the game.</p>
 */
public interface Describable {

    /**
     * What stands in the texts and files of users. If it has to change one day, the old one has to become one of the {@link #getLegacyIdentifiers()}.
     *
     * @return Has to be unique across all mods, so it should start with the ID of the mod. Can only have the characters {@code a-z}, {@code 0-9}, {@code _} and {@code -}.
     */
    @NotNull
    String getIdentifier();

    /**
     * Old identifiers that still work, so this can get a better one without breaking the texts and files that have an old one. Users never see them, and everything new gets written with {@link #getIdentifier()}. If something else has one of them as its normal identifier, that one wins.
     *
     * @return Can have all characters except for quotes. Gets called once while registering this.
     */
    @NotNull
    default List<String> getLegacyIdentifiers() {
        return List.of();
    }

    @NotNull
    String getDisplayName();

    /**
     * @return NULL if there is none.
     */
    @Nullable
    String getDescription();

    @NotNull
    Category getCategory();

    /**
     * All parameters this supports. Gets called once while registering this.
     */
    @NotNull
    default List<Parameter> getParameters() {
        return List.of();
    }

    /**
     * The identifier of what people should use instead of this entry, or NULL if there is nothing better. An entry with a successor is deprecated. It still has to work, but user interfaces can warn
     * about it.
     */
    @Nullable
    default String getSuccessor() {
        return null;
    }

    /**
     * If lists where people can pick something should show this entry. Return false to hide it, for example while it makes no sense. Every new list asks again, so the answer can change at any time.
     *
     * <p>Hidden entries still have to work, because texts and files can already use them.</p>
     */
    default boolean isShownInLists() {
        return true;
    }

    /**
     * Gets called right after this got registered.
     */
    default void onRegistered() {
    }

}
