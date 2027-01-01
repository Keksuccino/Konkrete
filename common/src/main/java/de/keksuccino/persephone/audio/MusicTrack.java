package de.keksuccino.persephone.audio;

import de.keksuccino.persephone.text.Translations;
import de.keksuccino.persephone.threading.BackgroundTask;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.InputStream;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/**
 * Everything there is to know about a track of Minecraft's background music, for example to show what's playing:
 *
 * <pre>{@code
 * MusicTrack.load(music.getSound()).thenAcceptAsync(track -> this.showTitle(track.title()), ClientExecutor.INSTANCE);
 * }</pre>
 *
 * <p>The names come from the language files, like in the "Now Playing" message of the game, and the duration comes from the sound file. So this also works for the music of mods and resource packs, as long as they have names for their
 * tracks. {@link de.keksuccino.persephone.event.client.AudioEvents#MUSIC_STARTED} tells when a track starts.</p>
 *
 * @param file The sound file, like {@code minecraft:sounds/music/game/clark.ogg}.
 * @param title In the language that the game had when this got loaded. NULL if the track has no name.
 * @param artist Also in the language of the game. NULL if the name of the track doesn't tell it.
 * @param duration NULL if the file is missing or broken.
 */
public record MusicTrack(@NotNull Identifier file, @Nullable String title, @Nullable String artist, @Nullable Duration duration) {

    private static final Logger LOGGER = LogManager.getLogger();
    /** The names look like {@code C418 - Clark}, but a lot of languages use a longer dash. */
    private static final Pattern ARTIST_SEPARATOR = Pattern.compile("\\s+[-\u2013\u2014]\\s+");

    public MusicTrack {
        Objects.requireNonNull(file);
    }

    /**
     * Collects everything about a track. Reads its file in the background, so the result is ready some milliseconds later.
     *
     * @param sound What {@link net.minecraft.client.resources.sounds.SoundInstance#getSound()} returns for music that already started.
     * @return Never fails. If something is missing, only that part of the track is NULL.
     */
    @NotNull
    public static CompletableFuture<MusicTrack> load(@NotNull Sound sound) {
        return load(sound, Minecraft.getInstance().getResourceManager());
    }

    @NotNull
    static CompletableFuture<MusicTrack> load(@NotNull Sound sound, @NotNull ResourceProvider resources) {
        Identifier file = sound.getPath();
        // The same key that Minecraft uses for its own message
        String name = Translations.find(sound.getLocation().toShortLanguageKey().replace('/', '.'));
        String[] parts = (name != null) ? ARTIST_SEPARATOR.split(name.strip(), 2) : new String[] { "" };
        String title = parts[parts.length - 1];
        String artist = (parts.length > 1) ? parts[0] : "";
        return BackgroundTask.start("Persephone-MusicTrackLoader", () -> new MusicTrack(file, title.isEmpty() ? null : title, artist.isEmpty() ? null : artist, readDuration(file, resources)));
    }

    @Nullable
    private static Duration readDuration(@NotNull Identifier file, @NotNull ResourceProvider resources) {
        try {
            Optional<Resource> resource = resources.getResource(file);
            if (resource.isEmpty()) return null;
            try (InputStream stream = resource.get().open()) {
                return OggDurationReader.read(stream);
            }
        } catch (Exception ex) {
            LOGGER.warn("[PERSEPHONE] Failed to read the duration of the music track '{}'!", file, ex);
            return null;
        }
    }

}
