package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.PathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads and checks web URLs without connecting to anything. Use {@link UrlBuilder} to build or change URLs, and {@link LinkOpener} to open them for the user.
 */
public final class WebUrls {

    /** Longer URLs don't work with most servers. */
    private static final int MAX_LENGTH = 8 * 1024;
    private static final String HEX_DIGITS = "0123456789ABCDEF";
    private static final String UNRESERVED_CHARACTERS = "-._~";
    private static final String PATH_CHARACTERS = UNRESERVED_CHARACTERS + "!$&'()*+,;=:@/";
    private static final String QUERY_CHARACTERS = PATH_CHARACTERS + "?";
    private static final Pattern PORT = Pattern.compile("\\d{0,5}");
    private static final Pattern SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:");
    /** Escaped dots count as well. */
    private static final Pattern DOT_SEGMENT = Pattern.compile("(?i)/(?:\\.|%2e){1,2}(?:/|$)");
    private static final Pattern COMPLETE_URL = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*://");
    private static final Pattern DOMAIN = Pattern.compile("(?i)localhost|\\d+\\.\\d+\\.\\d+\\.\\d+|\\[.+]|.+\\.(?=[^.]*[a-z])[^.]+\\.?");
    private static final Pattern SECRET_NAME = Pattern.compile("(?i).*(token|secret|pass|pwd|signature|credential|auth(?!or)|jwt|hash).*|.*key|pw|sig|code|sid|session.*|appid");
    /** Everyone who knows these URLs can use them. They belong to webhooks (like the ones of Discord and Slack), IFTTT and bots of Telegram. */
    private static final Pattern SECRET_PATH = Pattern.compile("(?i)(/(?:webhooks?/(?:[^/]+/)?|services/[^/]+/[^/]+/|with/key/|bot\\d+(?::|%3A)))[^/]+");
    /** Parameters without a name only are something like {@code ?download}, except if they are longer than this. */
    private static final int MAX_FLAG_LENGTH = 15;
    private static final String HIDDEN = "***";

    private WebUrls() {
    }

    // ---------------------------------------- Parsing ----------------------------------------

    /**
     * @return If this is a complete {@code http://} or {@code https://} URL. Doesn't check if anything exists there, {@link WebUtils#isReachable(String)} does that.
     */
    public static boolean isWebUrl(@Nullable String url) {
        return parse(url) != null;
    }

    /**
     * Reads a web URL and checks if it is valid. Unlike {@link URI#create(String)}, this never throws exceptions and escapes characters that are not allowed in URLs but common in links that got
     * typed or copied, like spaces, quotes, emojis or umlauts, also in domains. Reads links the same way as browsers, so the result leads to the same server. Only unusual ways to write IP addresses are
     * different: browsers read {@code 010.0.0.1} as {@code 8.0.0.1}, but Java as {@code 10.0.0.1}.
     *
     * @return The URL, or NULL if it isn't a complete {@code http://} or {@code https://} URL.
     */
    @Nullable
    public static URI parse(@Nullable String url) {
        return parse(url, "http", "https");
    }

    /**
     * Reads a link that a user typed, also without a scheme. Links like {@code discord.gg/example} get treated as {@code https://} links. Everything else works like in {@link #parse(String)}.
     *
     * @return The URL, or NULL if it isn't one. Without a scheme, only {@code localhost}, IP addresses and domains with a dot, like {@code example.com}, count as URL, because a lot of other text
     * would look like a link too. So {@code myserver:8080} returns NULL, but {@code https://myserver:8080} works.
     */
    @Nullable
    public static URI parseUserInput(@Nullable String url) {
        return parseUserInput(url, "https", "http", "https");
    }

    /**
     * Reads the URL of a WebSocket the way a user typed it. Turns {@code http://} into {@code ws://}, {@code https://} into {@code wss://}, and treats links without a scheme as {@code wss://}
     * links.
     *
     * @return The URL, or NULL if it isn't one. Without a scheme, the same rules as in {@link #parseUserInput(String)} decide what counts as URL, so {@code myserver:8080} doesn't.
     */
    @Nullable
    public static URI parseWebSocketUrl(@Nullable String url) {
        URI parsed = parseUserInput(url, "wss", "http", "https", "ws", "wss");
        if (parsed == null) return null;
        return switch (parsed.getScheme()) {
            case "http" -> URI.create("ws" + parsed.toString().substring("http".length()));
            case "https" -> URI.create("wss" + parsed.toString().substring("https".length()));
            default -> parsed;
        };
    }

    @Nullable
    private static URI parseUserInput(@Nullable String url, @NotNull String defaultScheme, @NotNull String... allowedSchemes) {
        if (url == null) return null;
        String text = url.strip();
        if (COMPLETE_URL.matcher(text).find()) return parse(text, allowedSchemes);
        URI parsed = parse(defaultScheme + "://" + (text.startsWith("//") ? text.substring(2) : text), allowedSchemes);
        // Without a scheme, a lot of things look like a URL that are something else, like mail addresses and version numbers
        return ((parsed != null) && (parsed.getRawUserInfo() == null) && DOMAIN.matcher(getHost(parsed)).matches()) ? parsed : null;
    }

    @Nullable
    private static URI parse(@Nullable String url, @NotNull String... allowedSchemes) {
        if (url == null) return null;
        String text = cleanUp(url);
        int schemeEnd = text.indexOf("://");
        if ((schemeEnd <= 0) || (text.length() > MAX_LENGTH)) return null;
        String scheme = text.substring(0, schemeEnd).toLowerCase(Locale.ROOT);
        if (!List.of(allowedSchemes).contains(scheme)) return null;
        String rest = text.substring(schemeEnd + 3);
        int authorityEnd = indexOfAny(rest, "/?#");
        String authority = escapeAuthority(rest.substring(0, authorityEnd));
        return (authority != null) ? toUri(scheme + "://" + authority + escapeReference(rest.substring(authorityEnd))) : null;
    }

    /**
     * Does what browsers do before they look at a link: links that got copied out of a text can have line breaks in them, and a backslash counts like a slash. If this would handle that in another way,
     * a link like {@code https://a.com\@b.com} would lead to another server than in a browser.
     */
    @NotNull
    private static String cleanUp(@NotNull String url) {
        String text = url.strip().replaceAll("[\\t\\r\\n]", "");
        int pathEnd = indexOfAny(text, "?#");
        return text.substring(0, pathEnd).replace('\\', '/') + text.substring(pathEnd);
    }

    /**
     * @param base The URL of the page that has the link.
     * @param link A link like browsers find it on a page: a complete URL, or something like {@code /file.zip}, {@code ../file.zip} or {@code ?page=2}.
     * @return The complete URL, or NULL if the link doesn't lead to a {@code http://} or {@code https://} URL.
     */
    @Nullable
    public static URI resolve(@NotNull URI base, @NotNull String link) {
        // Java can also do this, but follows an old version of the standard, which leads to other results than in browsers
        String text = cleanUp(link);
        if (SCHEME.matcher(text).find()) return parse(text);
        if (text.startsWith("//")) return parse(base.getScheme() + ":" + text);
        String start = base.getScheme() + "://" + base.getRawAuthority();
        if (text.startsWith("/")) return parse(start + text);
        String path = ((base.getRawPath() == null) || base.getRawPath().isEmpty()) ? "/" : base.getRawPath();
        if (text.startsWith("?")) return parse(start + path + text);
        if (text.isEmpty() || text.startsWith("#")) return parse(start + path + ((base.getRawQuery() != null) ? ("?" + base.getRawQuery()) : "") + text);
        return parse(start + path.substring(0, path.lastIndexOf('/') + 1) + text);
    }

    /**
     * @return The part between the scheme and the path, without illegal characters, or NULL if it isn't valid.
     */
    @Nullable
    private static String escapeAuthority(@NotNull String authority) {
        int userInfoEnd = authority.lastIndexOf('@');
        String userInfo = (userInfoEnd >= 0) ? (escape(authority.substring(0, userInfoEnd), UNRESERVED_CHARACTERS + "!$&'()*+,;=:", true) + "@") : "";
        String hostAndPort = authority.substring(userInfoEnd + 1);
        int portStart = hostAndPort.lastIndexOf(':');
        // The colons of IPv6 addresses don't start a port
        if (portStart < hostAndPort.lastIndexOf(']')) portStart = -1;
        String port = (portStart >= 0) ? hostAndPort.substring(portStart + 1) : "";
        if (!PORT.matcher(port).matches() || (!port.isEmpty() && (Integer.parseInt(port) > 65535))) return null;
        String host = DomainNames.toAscii((portStart >= 0) ? hostAndPort.substring(0, portStart) : hostAndPort);
        return (host != null) ? (userInfo + host + (port.isEmpty() ? "" : (":" + port))) : null;
    }

    /**
     * Escapes everything that comes after the domain. Keeps everything that is escaped already.
     */
    @NotNull
    private static String escapeReference(@NotNull String reference) {
        int fragmentStart = reference.indexOf('#');
        String fragment = (fragmentStart >= 0) ? ("#" + escapeQuery(reference.substring(fragmentStart + 1))) : "";
        String pathAndQuery = (fragmentStart >= 0) ? reference.substring(0, fragmentStart) : reference;
        int queryStart = pathAndQuery.indexOf('?');
        String query = (queryStart >= 0) ? ("?" + escapeQuery(pathAndQuery.substring(queryStart + 1))) : "";
        String path = (queryStart >= 0) ? pathAndQuery.substring(0, queryStart) : pathAndQuery;
        return removeDotSegments(escape(path, PATH_CHARACTERS, true)) + query + fragment;
    }

    /**
     * Solves {@code .} and {@code ..} in a path. Going up from the top just stays there.
     *
     * @param path Empty or starts with a slash.
     */
    @NotNull
    private static String removeDotSegments(@NotNull String path) {
        if (!DOT_SEGMENT.matcher(path).find()) return path;
        List<String> segments = new ArrayList<>();
        String[] parts = path.substring(1).split("/", -1);
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i].replaceAll("(?i)%2e", ".");
            boolean parent = part.equals("..");
            if (parent && !segments.isEmpty()) segments.removeLast();
            if (!parent && !part.equals(".")) {
                segments.add(parts[i]);
            } else if (i == (parts.length - 1)) {
                // The result still is a directory
                segments.add("");
            }
        }
        return "/" + String.join("/", segments);
    }

    @Nullable
    private static URI toUri(@NotNull String url) {
        try {
            return new URI(url);
        } catch (URISyntaxException ex) {
            return null;
        }
    }

    // ---------------------------------------- Reading ----------------------------------------

    /**
     * @param domains Domains like {@code youtube.com}.
     * @return If the URL leads to one of the domains or their subdomains, like {@code www.youtube.com}.
     */
    public static boolean isHost(@NotNull URI url, @NotNull String... domains) {
        String host = getHost(url);
        for (String domain : domains) {
            String lowerDomain = domain.toLowerCase(Locale.ROOT);
            if (host.equals(lowerDomain) || host.endsWith("." + lowerDomain)) return true;
        }
        return false;
    }

    /**
     * Also works with domains that have an underscore in them, for which {@link URI#getHost()} returns NULL.
     *
     * @return The domain or IP address in lower case, or an empty text if there is none.
     */
    @NotNull
    public static String getHost(@NotNull URI url) {
        String host = url.getHost();
        if (host == null) {
            String authority = (url.getRawAuthority() != null) ? url.getRawAuthority() : "";
            host = authority.substring(authority.lastIndexOf('@') + 1).replaceFirst(":\\d*$", "");
        }
        host = host.toLowerCase(Locale.ROOT);
        // The dot at the end is allowed but changes nothing
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    /**
     * @return All parameters after the {@code ?} in their original order. The names and values are decoded already. Every name can appear multiple times, and parameters without a value, like
     * {@code ?download}, have an empty text.
     */
    @NotNull
    public static Map<String, List<String>> getQueryParameters(@NotNull URI url) {
        Map<String, List<String>> parameters = new LinkedHashMap<>();
        for (String parameter : splitQuery(url.getRawQuery())) {
            if (parameter.isEmpty()) continue;
            int nameEnd = parameter.indexOf('=');
            String name = (nameEnd >= 0) ? parameter.substring(0, nameEnd) : parameter;
            parameters.computeIfAbsent(decodeQuery(name), key -> new ArrayList<>(1)).add((nameEnd >= 0) ? decodeQuery(parameter.substring(nameEnd + 1)) : "");
        }
        return parameters;
    }

    /**
     * @return The first value of the parameter, already decoded. An empty text if it has no value, like in {@code ?download}, or NULL if there is no parameter with that name.
     */
    @Nullable
    public static String getQueryParameter(@NotNull URI url, @NotNull String name) {
        List<String> values = getQueryParameters(url).get(name);
        return (values != null) ? values.getFirst() : null;
    }

    /**
     * @return Every part of the query, also empty ones, so the exact same query can get put together again.
     */
    @NotNull
    static List<String> splitQuery(@Nullable String rawQuery) {
        if (rawQuery == null) return List.of();
        return List.of(rawQuery.split("&", -1));
    }

    /**
     * The name can have characters that are not allowed in file names, so use {@link PathUtils#sanitizeFileName(String)} before creating a file with it.
     *
     * @return The last part of the path, or NULL if the URL ends with a {@code /} or has no path. Ignores everything after a {@code ?} or {@code #}.
     */
    @Nullable
    public static String getFileName(@NotNull URI url) {
        String path = url.getRawPath();
        if (path == null) return null;
        String name = decode(path.substring(path.lastIndexOf('/') + 1));
        return name.isEmpty() ? null : name;
    }

    /**
     * @return The extension of the file in lower case and without the dot, or an empty text if there is none.
     */
    @NotNull
    public static String getExtension(@NotNull URI url) {
        String fileName = getFileName(url);
        return (fileName != null) ? PathUtils.getExtension(fileName).toLowerCase(Locale.ROOT) : "";
    }

    /**
     * Hides passwords, tokens, API keys and similar in a URL, so it can go into logs and error messages, which users often share. The result is only for reading, so never use it for requests.
     *
     * <p>This finds secrets by their typical names, like {@code token} or {@code key}, and knows the secret links of some services, like webhooks of Discord. <b>Secrets in parameters with unusual
     * names and in other parts of the path stay visible.</b> The part after the {@code #} gets removed. URIs without a server, like {@code mailto:} links, stay completely unchanged.</p>
     */
    @NotNull
    public static String hideSecrets(@NotNull URI url) {
        if (url.getRawAuthority() == null) return url.toString();
        StringBuilder text = new StringBuilder((url.getScheme() != null) ? (url.getScheme() + "://") : "//");
        String authority = url.getRawAuthority();
        int userInfoEnd = authority.lastIndexOf('@');
        if (userInfoEnd >= 0) text.append(HIDDEN).append('@');
        text.append(authority, userInfoEnd + 1, authority.length());
        if (url.getRawPath() != null) text.append(SECRET_PATH.matcher(url.getRawPath()).replaceAll("$1" + Matcher.quoteReplacement(HIDDEN)));
        char separator = '?';
        for (String parameter : splitQuery(url.getRawQuery())) {
            int nameEnd = parameter.indexOf('=');
            boolean secret = (nameEnd >= 0) ? SECRET_NAME.matcher(decodeQuery(parameter.substring(0, nameEnd))).matches() : (parameter.length() > MAX_FLAG_LENGTH);
            // Without a name, there is no equals sign, so this only leaves an empty text
            text.append(separator).append(secret ? (parameter.substring(0, nameEnd + 1) + HIDDEN) : parameter);
            separator = '&';
        }
        // Some logins put their token behind the #, and it never matters for requests
        return text.toString();
    }

    /**
     * Hides passwords, tokens, API keys and similar in the text of a URL, so it can go into logs and error messages. Only finds typical ones, see {@link #hideSecrets(URI)}.
     *
     * @return The URL without its secrets, or {@code <invalid URL>} if the text isn't one.
     */
    @NotNull
    public static String hideSecrets(@NotNull String url) {
        URI parsed = parseUserInput(url, "https", "http", "https", "ws", "wss");
        return (parsed != null) ? hideSecrets(parsed) : "<invalid URL>";
    }

    // ---------------------------------------- Encoding ----------------------------------------

    /**
     * Escapes text, so it can be a single part of a path, or the name or value of a query parameter. {@link UrlBuilder} does that automatically.
     */
    @NotNull
    public static String encode(@NotNull String text) {
        return escape(text, UNRESERVED_CHARACTERS, false);
    }

    /**
     * The opposite of {@link #encode(String)}. Keeps everything that isn't escaped correctly.
     */
    @NotNull
    public static String decode(@NotNull String text) {
        if (text.indexOf('%') < 0) return text;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream decoded = new ByteArrayOutputStream(bytes.length);
        for (int i = 0; i < bytes.length; i++) {
            if ((bytes[i] == '%') && (i + 2 < bytes.length) && isHexDigit(bytes[i + 1]) && isHexDigit(bytes[i + 2])) {
                decoded.write((Character.digit(bytes[i + 1], 16) << 4) | Character.digit(bytes[i + 2], 16));
                i += 2;
            } else {
                decoded.write(bytes[i]);
            }
        }
        return decoded.toString(StandardCharsets.UTF_8);
    }

    /**
     * In queries, but nowhere else, a plus is an old way to write a space.
     */
    @NotNull
    static String decodeQuery(@NotNull String text) {
        return decode(text.replace('+', ' '));
    }

    /**
     * Only escapes what is not allowed in a query. Keeps everything that is escaped already.
     */
    @NotNull
    static String escapeQuery(@NotNull String text) {
        return escape(text, QUERY_CHARACTERS, true);
    }

    /**
     * @param allowedCharacters Everything except for ASCII letters and digits that doesn't have to get escaped.
     * @param keepEscapes If the text can have escaped characters already. A lonely percent sign still gets escaped, like in {@code 50%}.
     */
    @NotNull
    private static String escape(@NotNull String text, @NotNull String allowedCharacters, boolean keepEscapes) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        StringBuilder escaped = new StringBuilder(bytes.length + 16);
        for (int i = 0; i < bytes.length; i++) {
            char c = (char) (bytes[i] & 0xFF);
            boolean escape = keepEscapes && (c == '%') && (i + 2 < bytes.length) && isHexDigit(bytes[i + 1]) && isHexDigit(bytes[i + 2]);
            if (escape || isAsciiLetterOrDigit(c) || (allowedCharacters.indexOf(c) >= 0)) {
                escaped.append(c);
            } else {
                escaped.append('%').append(HEX_DIGITS.charAt(c >> 4)).append(HEX_DIGITS.charAt(c & 0xF));
            }
        }
        return escaped.toString();
    }

    private static boolean isAsciiLetterOrDigit(char c) {
        return ((c >= 'a') && (c <= 'z')) || ((c >= 'A') && (c <= 'Z')) || ((c >= '0') && (c <= '9'));
    }

    private static boolean isHexDigit(byte b) {
        return (b > 0) && (Character.digit((char) b, 16) >= 0);
    }

    /**
     * @return The index of the first of the characters, or the length of the text if it has none of them.
     */
    private static int indexOfAny(@NotNull String text, @NotNull String characters) {
        for (int i = 0; i < text.length(); i++) {
            if (characters.indexOf(text.charAt(i)) >= 0) return i;
        }
        return text.length();
    }

}
