package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.TrackFlag;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;

/**
 * Names of tracks, for menus where people choose the language of a video or its subtitles.
 */
public final class TrackNames {

    private static final String KEY = "persephone.video_player.track";
    /** Flags that make a difference between two tracks in the same language, the most important one first. */
    private static final TrackFlag[] NAMED_FLAGS = {TrackFlag.COMMENTARY, TrackFlag.FORCED, TrackFlag.VISUAL_IMPAIRED, TrackFlag.HEARING_IMPAIRED};

    private TrackNames() {
    }

    /**
     * Returns the language of a track in the language of the game, together with its title or purpose if it has one, like "German" or "German - Commentary". If the file tells nothing about the track,
     * the name only has its {@link TrackInfo#number()}, like "Track 3".<br>
     * Several tracks can have the same name, so menus have to remember the {@link TrackInfo} and not the name. The name of the language doesn't change together with the language of the game.
     */
    @NotNull
    public static Component get(@NotNull TrackInfo track) {
        return get(track, getGameLocale());
    }

    /**
     * The language that is selected in the game.
     */
    @NotNull
    static Locale getGameLocale() {
        return Locale.forLanguageTag(Minecraft.getInstance().getLanguageManager().getSelected().replace('_', '-'));
    }

    @NotNull
    static Component get(@NotNull TrackInfo track, @NotNull Locale locale) {
        String language = getLanguageName(track.language(), locale);
        Component title = getTitle(track);
        if (language == null) return (title != null) ? title : Component.translatable(KEY, track.number());
        return (title != null) ? Component.literal(language + " - ").append(title) : Component.literal(language);
    }

    @Nullable
    private static Component getTitle(@NotNull TrackInfo track) {
        if (track.name() != null) return Component.literal(track.name());
        for (TrackFlag flag : NAMED_FLAGS) {
            if (track.has(flag)) return Component.translatable(KEY + "." + flag.name().toLowerCase(Locale.ROOT));
        }
        return null;
    }

    @Nullable
    private static String getLanguageName(@Nullable String language, @NotNull Locale locale) {
        if (language == null) return null;
        String name = Locale.forLanguageTag(language).getDisplayName(locale);
        if (name.isEmpty()) return null;
        // Many languages write names of languages in lower case, which looks wrong at the start of an entry
        int length = Character.charCount(name.codePointAt(0));
        return name.substring(0, length).toUpperCase(locale) + name.substring(length);
    }

}
