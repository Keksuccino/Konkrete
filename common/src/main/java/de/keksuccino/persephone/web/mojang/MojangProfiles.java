package de.keksuccino.persephone.web.mojang;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.keksuccino.persephone.threading.RefreshingCache;
import de.keksuccino.persephone.web.UrlBuilder;
import de.keksuccino.persephone.web.WebLimits;
import de.keksuccino.persephone.web.WebRequest;
import de.keksuccino.persephone.web.WebStatusException;
import de.keksuccino.persephone.web.WebUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Finds the UUIDs, names, skins and capes of players, also if they are not on the same server.
 *
 * <ul>
 *     <li>The {@code get} methods never block and are safe in every frame, so they are the right ones for everything that gets shown. They return NULL until the result is there, and an empty
 *     {@link Optional} if there is no such player. NULL can also mean that the servers of Mojang can't be reached right now, so don't wait for a result forever.</li>
 *     <li>The {@code load} methods are for code that has to wait for the result. They don't block either, but return a future. It fails if the servers of Mojang can't be reached, which is not the
 *     same as a player that doesn't exist.</li>
 *     <li>Everything gets cached for half an hour, because Mojang only allows a limited number of requests. After a failure, it gets tried again after one minute, but only if someone still asks for
 *     it. Failures get logged in here already.</li>
 *     <li>On servers in offline mode, everybody can use every name. So looking up a name there can find an official player who is a different person.</li>
 * </ul>
 */
public final class MojangProfiles {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final Duration REFRESH_INTERVAL = Duration.ofMinutes(30L);
    private static final Duration RETRY_DELAY = Duration.ofMinutes(1L);
    private static final int MAX_CACHED_PLAYERS = 1024;
    private static final int MAX_PARALLEL_REQUESTS = 4;
    /** Official names have up to 16 characters, but some very old ones are longer. Mojang doesn't accept more than this. */
    private static final int MAX_NAME_LENGTH = 25;

    private static final MojangProfiles INSTANCE = new MojangProfiles("https://api.minecraftservices.com/minecraft/profile/lookup/name", "https://sessionserver.mojang.com/session/minecraft/profile");

    private final String nameUrl;
    private final String sessionUrl;
    private final RefreshingCache<String, Optional<PlayerProfile>> profilesByName = createCache((name, previous) -> this.fetchProfile(name));
    private final RefreshingCache<UUID, Optional<PlayerTextures>> texturesByUuid = createCache((uuid, previous) -> this.fetchTextures(uuid));

    MojangProfiles(@NotNull String nameUrl, @NotNull String sessionUrl) {
        this.nameUrl = nameUrl;
        this.sessionUrl = sessionUrl;
    }

    @NotNull
    private static <K, V> RefreshingCache<K, V> createCache(@NotNull RefreshingCache.Loader<K, V> loader) {
        return RefreshingCache.builder("Persephone-MojangProfiles", loader).refreshAfter(REFRESH_INTERVAL).retryAfter(RETRY_DELAY).maxEntries(MAX_CACHED_PLAYERS).maxParallelLoads(MAX_PARALLEL_REQUESTS).onFailure((key, failure) -> {
            if (!WebUtils.isStopped(failure)) LOGGER.error("[PERSEPHONE] Failed to load player from Mojang: {}", key, failure);
        }).build();
    }

    // ---------------------------------------- Shared instance ----------------------------------------

    /**
     * Finds the UUID and the exact name of a player with an official account. Never blocks, so call it again, for example in every frame, until the result is there.
     *
     * @param name Upper and lower case doesn't matter.
     * @return NULL if the result isn't there yet, which can also mean that Mojang can't be reached right now. {@link #loadProfile(String)} fails in that case. An empty {@link Optional} if there is
     * no player with this name.
     */
    @Nullable
    public static Optional<PlayerProfile> getProfile(@NotNull String name) {
        return INSTANCE.profile(name);
    }

    /**
     * Finds the skin, the cape and the current name of a player with an official account. Never blocks, so call it again, for example in every frame, until the result is there.
     *
     * @return NULL if the result isn't there yet, which can also mean that Mojang can't be reached right now. {@link #loadTextures(UUID)} fails in that case. An empty {@link Optional} if there is
     * no player with this UUID, which is the case for all players of offline servers.
     */
    @Nullable
    public static Optional<PlayerTextures> getTextures(@NotNull UUID uuid) {
        return INSTANCE.textures(uuid);
    }

    /**
     * Finds the skin and the cape of a player with an official account. Never blocks, so call it again, for example in every frame, until the result is there. Has to find the UUID first, so
     * {@link #getTextures(UUID)} is faster if the UUID is known.
     *
     * @param name Upper and lower case doesn't matter.
     * @return NULL if the result isn't there yet, which can also mean that Mojang can't be reached right now. {@link #loadTextures(String)} fails in that case. An empty {@link Optional} if there is
     * no player with this name.
     */
    @Nullable
    public static Optional<PlayerTextures> getTextures(@NotNull String name) {
        return INSTANCE.textures(name);
    }

    /**
     * Finds the UUID and the exact name of a player with an official account, for code that has to wait for the result. Doesn't block. {@link #getProfile(String)} is easier for everything that gets
     * shown.
     *
     * @param name Upper and lower case doesn't matter.
     * @return Completes in a background thread, so use methods like {@code thenAcceptAsync} with {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} to continue in the main thread.
     * Fails if Mojang can't be reached. The {@link Optional} is empty if there is no player with this name.
     */
    @NotNull
    public static CompletableFuture<Optional<PlayerProfile>> loadProfile(@NotNull String name) {
        return INSTANCE.loadProfileOf(name);
    }

    /**
     * Finds the skin and the cape of a player with an official account, for code that has to wait for the result. Doesn't block. {@link #getTextures(UUID)} is easier for everything that gets shown.
     *
     * <p>The result also has the current name of the player in {@link PlayerTextures#profile()}, so this is the way to find the name that belongs to a UUID.</p>
     *
     * @return Completes in a background thread, so use methods like {@code thenAcceptAsync} with {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} to continue in the main thread.
     * Fails if Mojang can't be reached. The {@link Optional} is empty if there is no player with this UUID, which is the case for all players of offline servers.
     */
    @NotNull
    public static CompletableFuture<Optional<PlayerTextures>> loadTextures(@NotNull UUID uuid) {
        return INSTANCE.loadTexturesOf(uuid);
    }

    /**
     * Finds the skin and the cape of a player with an official account, for code that has to wait for the result. Doesn't block. {@link #getTextures(String)} is easier for everything that gets
     * shown.
     *
     * @param name Upper and lower case doesn't matter.
     * @return Completes in a background thread, so use methods like {@code thenAcceptAsync} with {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} to continue in the main thread.
     * Fails if Mojang can't be reached. The {@link Optional} is empty if there is no player with this name.
     */
    @NotNull
    public static CompletableFuture<Optional<PlayerTextures>> loadTextures(@NotNull String name) {
        return INSTANCE.loadTexturesOf(name);
    }

    // ---------------------------------------- Lookup ----------------------------------------

    @Nullable
    Optional<PlayerProfile> profile(@NotNull String name) {
        return isPossibleName(name) ? this.profilesByName.get(normalizeName(name)) : Optional.empty();
    }

    @Nullable
    Optional<PlayerTextures> textures(@NotNull UUID uuid) {
        return this.texturesByUuid.get(uuid);
    }

    @Nullable
    Optional<PlayerTextures> textures(@NotNull String name) {
        Optional<PlayerProfile> profile = this.profile(name);
        if (profile == null) return null;
        return profile.isPresent() ? this.textures(profile.get().uuid()) : Optional.empty();
    }

    @NotNull
    CompletableFuture<Optional<PlayerProfile>> loadProfileOf(@NotNull String name) {
        return isPossibleName(name) ? this.profilesByName.load(normalizeName(name)) : CompletableFuture.completedFuture(Optional.empty());
    }

    @NotNull
    CompletableFuture<Optional<PlayerTextures>> loadTexturesOf(@NotNull UUID uuid) {
        return this.texturesByUuid.load(uuid);
    }

    @NotNull
    CompletableFuture<Optional<PlayerTextures>> loadTexturesOf(@NotNull String name) {
        return this.loadProfileOf(name).thenCompose(profile -> profile.isPresent() ? this.loadTexturesOf(profile.get().uuid()) : CompletableFuture.completedFuture(Optional.empty()));
    }

    private static boolean isPossibleName(@NotNull String name) {
        String trimmedName = name.strip();
        // The names "." and ".." would lead to another path
        return !trimmedName.isEmpty() && (trimmedName.length() <= MAX_NAME_LENGTH) && !trimmedName.equals(".") && !trimmedName.equals("..") && trimmedName.chars().allMatch(c -> (c > ' ') && (c < 127));
    }

    @NotNull
    private static String normalizeName(@NotNull String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------- Requests ----------------------------------------

    @NotNull
    private Optional<PlayerProfile> fetchProfile(@NotNull String name) throws IOException {
        return fetch(UrlBuilder.of(this.nameUrl).path(name).build(), MojangProfiles::parseProfile);
    }

    @NotNull
    private Optional<PlayerTextures> fetchTextures(@NotNull UUID uuid) throws IOException {
        return fetch(UrlBuilder.of(this.sessionUrl).path(uuid.toString().replace("-", "")).build(), MojangProfiles::parseTextures);
    }

    /**
     * @return Empty if there is no such player.
     */
    @NotNull
    private static <T> Optional<T> fetch(@NotNull URI url, @NotNull Function<JsonObject, T> parser) throws IOException {
        try {
            return WebRequest.get(url.toString()).limits(WebLimits.TEXT).fetch(response -> {
                if (response.getStatusCode() == 204) return Optional.empty();
                JsonElement json = response.readJson();
                try {
                    return Optional.of(parser.apply(json.getAsJsonObject()));
                } catch (RuntimeException ex) {
                    throw new IOException("Mojang sent something unexpected: " + url, ex);
                }
            });
        } catch (WebStatusException ex) {
            // Mojang answers with 400 if a name has characters that are not allowed, so nobody can have it
            if ((ex.getStatusCode() == 404) || (ex.getStatusCode() == 400)) return Optional.empty();
            throw ex;
        }
    }

    @NotNull
    private static PlayerProfile parseProfile(@NotNull JsonObject json) {
        return new PlayerProfile(parseUuid(json.get("id").getAsString()), json.get("name").getAsString());
    }

    @NotNull
    private static PlayerTextures parseTextures(@NotNull JsonObject json) {
        PlayerProfile profile = parseProfile(json);
        JsonArray properties = json.has("properties") ? json.getAsJsonArray("properties") : new JsonArray();
        for (JsonElement element : properties) {
            JsonObject property = element.getAsJsonObject();
            if (!property.get("name").getAsString().equals("textures")) continue;
            String value = new String(Base64.getDecoder().decode(property.get("value").getAsString()), StandardCharsets.UTF_8);
            JsonElement textures = JsonParser.parseString(value).getAsJsonObject().get("textures");
            if ((textures == null) || !textures.isJsonObject()) break;
            JsonObject allTextures = textures.getAsJsonObject();
            JsonObject skin = allTextures.getAsJsonObject("SKIN");
            JsonObject metadata = (skin != null) ? skin.getAsJsonObject("metadata") : null;
            boolean slim = (metadata != null) && metadata.has("model") && metadata.get("model").getAsString().equals("slim");
            return new PlayerTextures(profile, parseTextureUrl(skin), slim, parseTextureUrl(allTextures.getAsJsonObject("CAPE")), parseTextureUrl(allTextures.getAsJsonObject("ELYTRA")));
        }
        return new PlayerTextures(profile, null, false, null, null);
    }

    /**
     * Mojang still sends unencrypted URLs, but the server supports both.
     */
    @Nullable
    private static URI parseTextureUrl(@Nullable JsonObject texture) {
        if ((texture == null) || !texture.has("url")) return null;
        return URI.create(texture.get("url").getAsString().replaceFirst("^http://", "https://"));
    }

    /**
     * Mojang sends UUIDs without dashes.
     */
    @NotNull
    static UUID parseUuid(@NotNull String uuid) {
        if (uuid.length() != 32) return UUID.fromString(uuid);
        return new UUID(Long.parseUnsignedLong(uuid, 0, 16, 16), Long.parseUnsignedLong(uuid, 16, 32, 16));
    }

}
