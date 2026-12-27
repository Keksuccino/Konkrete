package de.keksuccino.persephone.web.update;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.URI;
import java.time.Instant;

/**
 * A version of a mod that is newer than the installed one.
 *
 * @param version The version number the way the developer wrote it, like {@code 3.11.3-26.4-fabric}.
 * @param title The name of the release.
 * @param page Where the user can read more about it and download it. Open it with {@link de.keksuccino.persephone.web.LinkOpener}.
 * @param preRelease If this is an alpha, beta or similar.
 * @param publishedAt NULL if the website didn't tell it.
 */
public record UpdateInfo(@NotNull String version, @NotNull String title, @NotNull URI page, boolean preRelease, @Nullable Instant publishedAt) {
}
