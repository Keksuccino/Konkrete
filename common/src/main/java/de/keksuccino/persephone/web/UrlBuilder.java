package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Builds URLs out of single parts and escapes everything that needs it. Changes to an existing URL never touch its other parts.
 *
 * <pre>{@code
 * URI url = UrlBuilder.of("https://api.example.com/v2").path("projects", projectName).query("sort", "newest").build();
 * }</pre>
 */
public final class UrlBuilder {

    private static final Set<String> SCHEMES = Set.of("http", "https", "ws", "wss");

    private final String origin;
    private String path;
    /** Every parameter is one escaped {@code name=value} pair. Can also have empty parts, if the original URL has them. */
    private final List<String> parameters;
    @Nullable
    private String fragment;

    private UrlBuilder(@NotNull URI url) {
        this.origin = url.getScheme() + "://" + url.getRawAuthority();
        this.path = (url.getRawPath() != null) ? url.getRawPath() : "";
        this.parameters = new ArrayList<>(WebUrls.splitQuery(url.getRawQuery()));
        this.fragment = url.getRawFragment();
    }

    /**
     * @throws IllegalArgumentException If this isn't a complete web URL. Check URLs of users with {@link WebUrls#parseUserInput(String)} first.
     */
    @NotNull
    public static UrlBuilder of(@NotNull String url) {
        URI parsed = WebUrls.parse(url);
        if (parsed == null) throw new IllegalArgumentException("Not a web URL: " + WebUrls.hideSecrets(url));
        return new UrlBuilder(parsed);
    }

    /**
     * @param url A complete URL for the web or a WebSocket.
     */
    @NotNull
    public static UrlBuilder of(@NotNull URI url) {
        boolean valid = (url.getRawAuthority() != null) && (url.getScheme() != null) && SCHEMES.contains(url.getScheme().toLowerCase(Locale.ROOT));
        if (!valid) throw new IllegalArgumentException("Not a web URL: " + WebUrls.hideSecrets(url));
        return new UrlBuilder(url);
    }

    /**
     * Adds parts to the end of the path. A slash in a part gets escaped, so nothing in it can lead to another path.
     *
     * @param parts Every part is a single name without slashes, and must not be escaped yet, because it would get escaped twice.
     * @throws IllegalArgumentException If a part is {@code .} or {@code ..}, because servers would treat it as a directory. Check text of users for that first.
     */
    @NotNull
    public UrlBuilder path(@NotNull String... parts) {
        StringBuilder newPath = new StringBuilder(this.path);
        for (String part : parts) {
            // Servers would treat these as "this directory" and "parent directory", and escaping dots changes nothing about that
            if (part.equals(".") || part.equals("..")) throw new IllegalArgumentException("Not allowed as part of a path: " + part);
            if (newPath.isEmpty() || (newPath.charAt(newPath.length() - 1) != '/')) newPath.append('/');
            newPath.append(WebUrls.encode(part));
        }
        this.path = newPath.toString();
        return this;
    }

    /**
     * Adds a query parameter. Existing ones with the same name stay.
     */
    @NotNull
    public UrlBuilder query(@NotNull String name, @NotNull Object value) {
        // The URL only has a question mark so far, so there is nothing to keep in front of the parameter
        if (this.parameters.equals(List.of(""))) this.parameters.clear();
        this.parameters.add(WebUrls.encode(name) + "=" + WebUrls.encode(value.toString()));
        return this;
    }

    /**
     * Adds a query parameter and removes all existing ones with the same name.
     */
    @NotNull
    public UrlBuilder setQuery(@NotNull String name, @NotNull Object value) {
        return this.removeQuery(name).query(name, value);
    }

    @NotNull
    public UrlBuilder removeQuery(@NotNull String name) {
        this.parameters.removeIf(parameter -> WebUrls.decodeQuery(parameter.split("=", 2)[0]).equals(name));
        return this;
    }

    /**
     * Sets the part after the {@code #}, or removes it if it is NULL. Some websites have a whole path with parameters there, so this only escapes what isn't allowed at all.
     */
    @NotNull
    public UrlBuilder fragment(@Nullable String fragment) {
        this.fragment = (fragment != null) ? WebUrls.escapeQuery(fragment) : null;
        return this;
    }

    @NotNull
    public URI build() {
        StringBuilder url = new StringBuilder(this.origin).append(this.path);
        if (!this.parameters.isEmpty()) url.append('?').append(String.join("&", this.parameters));
        if (this.fragment != null) url.append('#').append(this.fragment);
        return URI.create(url.toString());
    }

    @Override
    public String toString() {
        return this.build().toString();
    }

}
