package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.Chapter;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.Locale;

/**
 * Names of chapters, for menus and seek bars.
 */
public final class ChapterNames {

    private static final String KEY = "persephone.video_player.chapter";

    private ChapterNames() {
    }

    /**
     * Returns the name of a chapter in the language of the game. If the video doesn't have it in this language, it's the English one, or the first one of the video. Chapters without a name have their
     * {@link Chapter#number()} instead, like "Chapter 3".<br>
     * Several chapters can have the same name, so menus have to remember the {@link Chapter} and not the name. A name that comes from the video doesn't change together with the language of the game.
     */
    @NotNull
    public static Component get(@NotNull Chapter chapter) {
        return get(chapter, TrackNames.getGameLocale());
    }

    @NotNull
    static Component get(@NotNull Chapter chapter, @NotNull Locale locale) {
        String name = chapter.getName(locale);
        return (name != null) ? Component.literal(name) : Component.translatable(KEY, chapter.number());
    }

}
