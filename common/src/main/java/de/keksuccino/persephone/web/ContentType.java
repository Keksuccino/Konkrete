package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The type of a file or text on the web, like {@code image/png} or {@code text/html; charset=utf-8}.
 *
 * @param mimeType In lower case and without anything after it, like {@code image/png}. This is the part to compare, because servers can add a charset to every type.
 * @param charset The encoding of the text, or NULL if the server didn't tell it or if Java doesn't know it.
 */
public record ContentType(@NotNull String mimeType, @Nullable Charset charset) {

    private static final Pattern CHARSET = Pattern.compile("(?i);\\s*charset\\s*=\\s*[\"']?([^\"';\\s]+)");
    /** The first extension of every type is the most common one. */
    private static final String[][] KNOWN_TYPES = {
            {"text/plain", "txt", "log"}, {"text/html", "html", "htm"}, {"text/css", "css"}, {"text/csv", "csv"}, {"text/markdown", "md"}, {"text/javascript", "js"},
            {"application/json", "json"}, {"application/xml", "xml"}, {"application/pdf", "pdf"},
            {"application/zip", "zip"}, {"application/java-archive", "jar"}, {"application/gzip", "gz", "tgz"}, {"application/x-7z-compressed", "7z"}, {"application/x-tar", "tar"},
            {"image/png", "png"}, {"image/jpeg", "jpg", "jpeg"}, {"image/gif", "gif"}, {"image/webp", "webp"}, {"image/apng", "apng"}, {"image/avif", "avif"}, {"image/bmp", "bmp"}, {"image/svg+xml", "svg"}, {"image/x-icon", "ico"},
            {"audio/ogg", "ogg", "oga"}, {"audio/mpeg", "mp3"}, {"audio/wav", "wav"}, {"audio/flac", "flac"}, {"audio/mp4", "m4a"},
            {"video/mp4", "mp4", "m4v"}, {"video/webm", "webm"}, {"video/x-matroska", "mkv"}, {"video/quicktime", "mov"}, {"video/ogg", "ogv"},
            {"font/ttf", "ttf"}, {"font/otf", "otf"}, {"font/woff", "woff"}, {"font/woff2", "woff2"}
    };
    private static final Map<String, String> TYPES_BY_EXTENSION = new HashMap<>();
    private static final Map<String, String> EXTENSIONS_BY_TYPE = new HashMap<>();

    static {
        for (String[] type : KNOWN_TYPES) {
            EXTENSIONS_BY_TYPE.put(type[0], type[1]);
            for (int i = 1; i < type.length; i++) {
                TYPES_BY_EXTENSION.put(type[i], type[0]);
            }
        }
    }

    /** The type of everything that has no known type. */
    public static final ContentType UNKNOWN = new ContentType("application/octet-stream", null);

    /**
     * @param header The value of a {@code Content-Type} header.
     * @return {@link #UNKNOWN} if there is no usable type in it.
     */
    @NotNull
    public static ContentType parse(@Nullable String header) {
        if (header == null) return UNKNOWN;
        String mimeType = header.split("[;,]", 2)[0].strip().toLowerCase(Locale.ROOT);
        return (mimeType.indexOf('/') > 0) ? new ContentType(mimeType, parseCharset(header)) : UNKNOWN;
    }

    /**
     * Only looks at the extension of the file.
     *
     * @param extension Without the dot.
     * @return {@link #UNKNOWN} if the extension isn't a common one.
     */
    @NotNull
    public static ContentType ofExtension(@NotNull String extension) {
        String mimeType = TYPES_BY_EXTENSION.get(extension.toLowerCase(Locale.ROOT));
        return (mimeType != null) ? new ContentType(mimeType, null) : UNKNOWN;
    }

    /**
     * @return The most common extension of files with this type, without the dot, or NULL if there is none.
     */
    @Nullable
    public String getExtension() {
        return EXTENSIONS_BY_TYPE.get(this.mimeType);
    }

    /**
     * @param mimeType A type like {@code image/png}, or a group of types like {@code image/*}.
     */
    public boolean is(@NotNull String mimeType) {
        String expected = mimeType.toLowerCase(Locale.ROOT);
        return expected.endsWith("/*") ? this.mimeType.startsWith(expected.substring(0, expected.length() - 1)) : this.mimeType.equals(expected);
    }

    @Nullable
    private static Charset parseCharset(@NotNull String header) {
        Matcher matcher = CHARSET.matcher(header);
        if (!matcher.find()) return null;
        try {
            return Charset.forName(matcher.group(1));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * @return The type the way it gets written in a header.
     */
    @Override
    public String toString() {
        return (this.charset != null) ? (this.mimeType + "; charset=" + this.charset.name().toLowerCase(Locale.ROOT)) : this.mimeType;
    }

}
