package de.keksuccino.persephone.placeholder;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * The common categories of placeholders. Mods can also use their own ones, because {@link Placeholder#getCategory()} is just a text.
 */
public enum PlaceholderCategory {

    CLIENT("client"),
    GUI("gui"),
    PLAYER("player"),
    WORLD("world"),
    SERVER("server"),
    REALTIME("realtime"),
    ADVANCED("advanced"),
    AUDIO("audio"),
    VIDEO("video"),
    /** For everything that fits nowhere else. Lists show it last. */
    OTHER("other");

    private final String localizationKey;

    PlaceholderCategory(@NotNull String name) {
        this.localizationKey = "persephone.placeholders.categories." + name;
    }

    @NotNull
    public String getLocalizationKey() {
        return this.localizationKey;
    }

    /**
     * The localized name, which is what {@link Placeholder#getCategory()} has to return.
     */
    @NotNull
    public String getDisplayName() {
        return Component.translatable(this.localizationKey).getString();
    }

}
