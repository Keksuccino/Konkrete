package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the file name out of {@code Content-Disposition} headers.
 */
final class ContentDisposition {

    /** Values can be in quotes, and can have semicolons and escaped quotes in them then. Never goes back to try something else, because that would need a huge stack for long values. */
    private static final Pattern PARAMETER = Pattern.compile(";\\s*([^=;\\s]+)\\s*=\\s*(?:\"((?:[^\"\\\\]++|\\\\.)*+)\"|([^;]*))");
    private static final Pattern EXTENDED_VALUE = Pattern.compile("([^']*)'[^']*'(.*)");
    /** Browsers don't unescape names completely, because old servers send Windows paths without escaping them. */
    private static final Pattern ESCAPED_CHARACTER = Pattern.compile("\\\\([\"\\\\])");

    private ContentDisposition() {
    }

    /**
     * @return The name the server wants the file to have, or NULL if there is none. Never trust it, because it can have anything in it, including paths.
     */
    @Nullable
    static String parseFileName(@Nullable String header) {
        if (header == null) return null;
        String fileName = null;
        Matcher matcher = PARAMETER.matcher(header);
        while (matcher.find()) {
            boolean quoted = matcher.group(2) != null;
            String value = quoted ? ESCAPED_CHARACTER.matcher(matcher.group(2)).replaceAll("$1") : matcher.group(3).strip();
            if (matcher.group(1).equalsIgnoreCase("filename*")) {
                String extendedName = decodeExtendedValue(value);
                // This is the modern way to send names, so it wins over the normal one
                if ((extendedName != null) && !extendedName.isBlank()) return extendedName;
            } else if (matcher.group(1).equalsIgnoreCase("filename") && !value.isBlank()) {
                // Some servers also escape it like in URLs
                fileName = WebUrls.decode(HeaderText.decode(value));
            }
        }
        return fileName;
    }

    /**
     * Reads values like {@code UTF-8''na%C3%AFve.txt}.
     */
    @Nullable
    private static String decodeExtendedValue(@NotNull String value) {
        Matcher matcher = EXTENDED_VALUE.matcher(value);
        if (!matcher.matches()) return null;
        try {
            Charset charset = Charset.forName(matcher.group(1));
            if (charset.equals(StandardCharsets.UTF_8)) return WebUrls.decode(matcher.group(2));
            return URLDecoder.decode(matcher.group(2).replace("+", "%2B"), charset);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

}
