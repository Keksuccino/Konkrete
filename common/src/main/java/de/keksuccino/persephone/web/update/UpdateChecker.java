package de.keksuccino.persephone.web.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.text.VersionUtils;
import de.keksuccino.persephone.threading.BackgroundTask;
import de.keksuccino.persephone.threading.ClientExecutor;
import de.keksuccino.persephone.web.UrlBuilder;
import de.keksuccino.persephone.web.WebLimits;
import de.keksuccino.persephone.web.WebRequest;
import de.keksuccino.persephone.web.WebResponse;
import net.minecraft.SharedConstants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.net.URI;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * Checks if there is a newer version of a mod on Modrinth or GitHub. Only tells about it and never downloads or installs anything.
 *
 * <pre>{@code
 * UpdateChecker.modrinth("my-mod").installedMod("mymod").checkAsync().whenCompleteAsync((update, failure) -> {
 *     if (failure != null) {
 *         LOGGER.warn("Failed to check for updates", failure);
 *     } else {
 *         update.ifPresent(this::showUpdate);
 *     }
 * }, ClientExecutor.INSTANCE);
 * }</pre>
 *
 * <p>Always call {@link #installedMod(String)} or {@link #installedVersion(String)} before checking. Without the installed version, there is nothing to compare with, so every check fails.</p>
 *
 * <p>Both websites only allow a limited number of requests (GitHub only 60 per hour), so checking once per launch is best.</p>
 */
public final class UpdateChecker {

    private static final String MODRINTH_API_URL = "https://api.modrinth.com/v2";
    private static final String MODRINTH_URL = "https://modrinth.com";
    private static final String GITHUB_API_URL = "https://api.github.com";

    private final URI url;
    private final ReleaseParser parser;
    private final WebRequest request;
    @Nullable
    private String installedVersion;
    private boolean includesPreReleases = false;
    private UnaryOperator<String> versionReader = UnaryOperator.identity();

    private UpdateChecker(@NotNull URI url, @NotNull ReleaseParser parser) {
        this.url = url;
        this.parser = parser;
        this.request = WebRequest.get(url.toString()).limits(WebLimits.TEXT);
    }

    /**
     * Looks at the versions of a project on Modrinth. Only finds versions for the current mod loader and Minecraft version.
     *
     * @param project The ID or the name of the project in its URL, like {@code my-mod}.
     */
    @NotNull
    public static UpdateChecker modrinth(@NotNull String project) {
        // Fabric has its own names for snapshots, so asking the mod loader for the version would only work for full releases
        return modrinth(project, List.of(Services.PLATFORM.getPlatformName()), List.of(SharedConstants.getCurrentVersion().id()));
    }

    /**
     * Looks at the versions of a project on Modrinth, also for other mod loaders and Minecraft versions than the current ones.
     *
     * @param project The ID or the name of the project in its URL, like {@code my-mod}.
     * @param loaders The versions have to support at least one of these, like {@code fabric}. An empty list allows all of them.
     * @param minecraftVersions The versions have to support at least one of these, like {@code 26.4}. An empty list allows all of them.
     */
    @NotNull
    public static UpdateChecker modrinth(@NotNull String project, @NotNull List<String> loaders, @NotNull List<String> minecraftVersions) {
        return modrinth(MODRINTH_API_URL, project, loaders, minecraftVersions);
    }

    @NotNull
    static UpdateChecker modrinth(@NotNull String apiUrl, @NotNull String project, @NotNull List<String> loaders, @NotNull List<String> minecraftVersions) {
        // The changelogs of all versions together can be huge
        UrlBuilder url = UrlBuilder.of(apiUrl).path("project", project, "version").query("include_changelog", false);
        if (!loaders.isEmpty()) url.query("loaders", toJsonArray(loaders));
        if (!minecraftVersions.isEmpty()) url.query("game_versions", toJsonArray(minecraftVersions));
        return new UpdateChecker(url.build(), json -> parseModrinthVersion(json, project));
    }

    /**
     * Looks at the newest 100 releases of a repository on GitHub. They have no information about mod loaders and Minecraft versions, so this is best for mods that only have one file per release.
     */
    @NotNull
    public static UpdateChecker gitHub(@NotNull String owner, @NotNull String repository) {
        return gitHub(GITHUB_API_URL, owner, repository);
    }

    @NotNull
    static UpdateChecker gitHub(@NotNull String apiUrl, @NotNull String owner, @NotNull String repository) {
        UpdateChecker checker = new UpdateChecker(UrlBuilder.of(apiUrl).path("repos", owner, repository, "releases").query("per_page", 100).build(), UpdateChecker::parseGitHubRelease);
        checker.request.header("Accept", "application/vnd.github+json");
        return checker;
    }

    // ---------------------------------------- Options ----------------------------------------

    /**
     * Compares with the version of a loaded mod, and tells the website which mod is asking.
     */
    @NotNull
    public UpdateChecker installedMod(@NotNull String modId) {
        this.request.userAgentOfMod(modId);
        return this.installedVersion(Services.PLATFORM.getModVersion(modId));
    }

    /**
     * Sets the version to compare with. {@link #installedMod(String)} is easier for loaded mods, because it finds the version by itself.
     */
    @NotNull
    public UpdateChecker installedVersion(@NotNull String version) {
        this.installedVersion = Objects.requireNonNull(version);
        return this;
    }

    /**
     * Also finds alphas, betas and similar. By default, only finished versions count.
     */
    @NotNull
    public UpdateChecker includePreReleases() {
        this.includesPreReleases = true;
        return this;
    }

    /**
     * Only needed if the version numbers on the website start with something that looks like the version of the mod but isn't, like the Minecraft version in {@code 26.4-1.4.2}. Versions like
     * {@code mc26.4-1.4.2} and {@code 1.4.2-fabric} work without this, see {@link VersionUtils}.
     *
     * @param reader Gets the version number of a release, like {@code 26.4-1.4.2}, and returns the version of the mod, like {@code 1.4.2}. Doesn't get the installed version, so that one already has
     * to look like the result.
     */
    @NotNull
    public UpdateChecker readVersionsWith(@NotNull UnaryOperator<String> reader) {
        this.versionReader = Objects.requireNonNull(reader);
        return this;
    }

    // ---------------------------------------- Checking ----------------------------------------

    /**
     * Asks the website for the newest version in the background. Never blocks, so it is safe in the main thread.
     *
     * <p><b>Nobody logs failures</b>, so always handle them, for example with {@code whenCompleteAsync}. They are normal, because the user could have no internet connection. The same things can go
     * wrong as in {@link #check()}.</p>
     *
     * @return The newest version, or an empty {@link Optional} if there is none that is newer than the installed one. Arrives in a background thread, so use methods like {@code thenAcceptAsync}
     * with {@link ClientExecutor#INSTANCE} to continue in the main thread.
     */
    @NotNull
    public BackgroundTask<Optional<UpdateInfo>> checkAsync() {
        return BackgroundTask.start("Persephone-UpdateChecker", this::check);
    }

    /**
     * Asks the website for the newest version. Blocks until it answered, so never use this in the main thread. {@link #checkAsync()} does the same in the background.
     *
     * @return The newest version, or empty if there is none that is newer than the installed one. Also empty if the website has no version for the mod loader and Minecraft version, or if it only
     * has pre-releases and {@link #includePreReleases()} wasn't called. So this doesn't always mean that the mod is up to date.
     * @throws IOException If the website can't be reached, doesn't know the project, got too many requests, or sends something unexpected.
     * @throws IllegalStateException If nobody set the installed version.
     */
    @NotNull
    public Optional<UpdateInfo> check() throws IOException {
        String currentVersion = this.installedVersion;
        if (currentVersion == null) throw new IllegalStateException("The installed version is missing");
        JsonElement answer = this.request.fetch(WebResponse::readJson);
        List<UpdateInfo> releases = new ArrayList<>();
        try {
            for (JsonElement release : answer.getAsJsonArray()) {
                UpdateInfo info = this.parser.parse(release.getAsJsonObject());
                if ((info != null) && (this.includesPreReleases || !info.preRelease())) releases.add(info);
            }
        } catch (RuntimeException ex) {
            throw new IOException("The website sent something unexpected: " + this.url, ex);
        }
        Comparator<UpdateInfo> byVersion = Comparator.comparing(release -> this.versionReader.apply(release.version()), VersionUtils.ORDER);
        return releases.stream().max(byVersion).filter(release -> VersionUtils.isNewer(this.versionReader.apply(release.version()), currentVersion));
    }

    // ---------------------------------------- Websites ----------------------------------------

    @Nullable
    private static UpdateInfo parseModrinthVersion(@NotNull JsonObject json, @NotNull String project) {
        // Developers can hide versions, for example because they are broken
        if (json.has("status") && !json.get("status").getAsString().equals("listed")) return null;
        URI page = UrlBuilder.of(MODRINTH_URL).path("project", project, "version", json.get("id").getAsString()).build();
        boolean preRelease = !json.get("version_type").getAsString().equals("release");
        return new UpdateInfo(json.get("version_number").getAsString(), json.get("name").getAsString(), page, preRelease, parseDate(json.get("date_published")));
    }

    @Nullable
    private static UpdateInfo parseGitHubRelease(@NotNull JsonObject json) {
        if (json.get("draft").getAsBoolean()) return null;
        String version = json.get("tag_name").getAsString();
        // The name is optional
        JsonElement name = json.get("name");
        String title = ((name != null) && !name.isJsonNull() && !name.getAsString().isBlank()) ? name.getAsString() : version;
        return new UpdateInfo(version, title, URI.create(json.get("html_url").getAsString()), json.get("prerelease").getAsBoolean(), parseDate(json.get("published_at")));
    }

    @Nullable
    private static Instant parseDate(@Nullable JsonElement date) {
        if ((date == null) || date.isJsonNull()) return null;
        try {
            return Instant.parse(date.getAsString());
        } catch (DateTimeException ex) {
            return null;
        }
    }

    @NotNull
    private static JsonArray toJsonArray(@NotNull List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    @FunctionalInterface
    private interface ReleaseParser {

        /**
         * @return NULL if the release isn't public.
         */
        @Nullable UpdateInfo parse(@NotNull JsonObject json);

    }

}
