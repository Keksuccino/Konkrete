package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.web.WebStatusException;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.FileNotFoundException;
import java.net.HttpURLConnection;
import java.nio.file.NoSuchFileException;
import java.util.Locale;

/**
 * Localized texts that tell the user why a video can't get played.
 */
final class VideoErrorMessages {

    private static final String KEY_PREFIX = "persephone.video_player.error.";

    private VideoErrorMessages() {
    }

    @NotNull
    static Component get(@NotNull Exception error) {
        if (error instanceof VideoFormatException formatError) {
            VideoFormatException.Problem problem = formatError.getProblem();
            String key = KEY_PREFIX + problem.name().toLowerCase(Locale.ROOT);
            // The details of broken data are only for the log
            return (problem == VideoFormatException.Problem.BROKEN_DATA) ? Component.translatable(key) : Component.translatable(key, formatError.getDetails());
        }
        Throwable cause = (error instanceof StreamSource.LoadingException) ? error.getCause() : error;
        if (cause instanceof StreamSource.DriveFullException) return Component.translatable(KEY_PREFIX + "drive_full");
        if (isNotFound(cause)) return Component.translatable(KEY_PREFIX + "not_found");
        return Component.translatable(KEY_PREFIX + ((error instanceof StreamSource.LoadingException) ? "loading_failed" : "unexpected"));
    }

    /**
     * Tells why subtitles can't get shown.
     */
    @NotNull
    static Component getForSubtitles(@NotNull Exception error) {
        boolean unknownFormat = (error instanceof VideoFormatException formatError) && (formatError.getProblem() == VideoFormatException.Problem.SUBTITLE_FORMAT);
        return unknownFormat ? get(error) : Component.translatable(KEY_PREFIX + (isNotFound(error) ? "subtitles_not_found" : "subtitles"));
    }

    private static boolean isNotFound(@Nullable Throwable cause) {
        if (cause instanceof WebStatusException status) return (status.getStatusCode() == HttpURLConnection.HTTP_NOT_FOUND) || (status.getStatusCode() == HttpURLConnection.HTTP_GONE);
        return (cause instanceof NoSuchFileException) || (cause instanceof FileNotFoundException);
    }

}
