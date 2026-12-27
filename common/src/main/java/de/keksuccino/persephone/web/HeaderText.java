package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.http.HttpHeaders;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Reads and writes the values of HTTP headers.
 */
final class HeaderText {

    // The predefined formatter for this leaves out the zero in front of the days 1 to 9, which some servers don't understand
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.ROOT).withZone(ZoneOffset.UTC);

    private HeaderText() {
    }

    /**
     * Officially, headers can only have ASCII characters, but many servers send UTF-8 anyway. Java reads all headers as ISO 8859-1, so the original bytes are still there.
     */
    @NotNull
    static String decode(@NotNull String value) {
        // Java can't have created these characters, so the text is correct already
        if (!value.chars().allMatch(c -> c <= 255)) return value;
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(value.getBytes(StandardCharsets.ISO_8859_1))).toString();
        } catch (CharacterCodingException ex) {
            return value;
        }
    }

    @NotNull
    static String formatDate(@NotNull Instant date) {
        return DATE.format(date);
    }

    /**
     * @return NULL if this is no valid date.
     */
    @Nullable
    static Instant parseDate(@Nullable String value) {
        if (value == null) return null;
        try {
            return ZonedDateTime.parse(value.strip(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (DateTimeException ex) {
            return null;
        }
    }

    /**
     * @param value The value of a {@code Retry-After} header, which is either a number of seconds or a date.
     * @return NULL if the server didn't ask for a delay.
     */
    @Nullable
    static Duration parseRetryDelay(@Nullable String value, @NotNull Instant now) {
        if (value == null) return null;
        try {
            return Duration.ofSeconds(Math.max(0L, Long.parseLong(value.strip())));
        } catch (NumberFormatException ex) {
            Instant date = parseDate(value);
            if (date == null) return null;
            return date.isAfter(now) ? Duration.between(now, date) : Duration.ZERO;
        }
    }

    /**
     * @return -1 if the server didn't tell the size.
     */
    static long parseLength(@NotNull HttpHeaders headers) {
        try {
            return headers.firstValueAsLong("Content-Length").orElse(-1L);
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }

}
