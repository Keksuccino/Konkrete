package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Converts text and data to Base64 and hex, and back. Invalid input never causes exceptions, because it often comes from users or the internet.<br>
 * Use {@link de.keksuccino.persephone.file.HashAlgorithm#hashText(String)} to hash text.
 */
public final class TextEncoding {

    private TextEncoding() {
    }

    @NotNull
    public static String encodeBase64(@NotNull String text) {
        return encodeBase64(text.getBytes(StandardCharsets.UTF_8));
    }

    @NotNull
    public static String encodeBase64(byte @NotNull [] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    /**
     * Works like {@link #decodeBase64(String)}, but for text.
     */
    @Nullable
    public static String decodeBase64Text(@NotNull String base64) {
        byte[] data = decodeBase64(base64);
        return (data != null) ? new String(data, StandardCharsets.UTF_8) : null;
    }

    /**
     * Decodes normal and URL-safe Base64. Ignores whitespace and doesn't need the {@code =} at the end.
     *
     * @return NULL if the text is no valid Base64.
     */
    public static byte @Nullable [] decodeBase64(@NotNull String base64) {
        StringBuilder normalized = new StringBuilder(base64.length());
        for (int i = 0; i < base64.length(); i++) {
            char character = base64.charAt(i);
            if (Character.isWhitespace(character)) continue;
            normalized.append(switch (character) {
                case '-' -> '+';
                case '_' -> '/';
                default -> character;
            });
        }
        try {
            return Base64.getDecoder().decode(normalized.toString());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * @return Two lower case characters for every byte.
     */
    @NotNull
    public static String encodeHex(byte @NotNull [] data) {
        return HexFormat.of().formatHex(data);
    }

    /**
     * @param hex Two characters for every byte, in upper or lower case.
     * @return NULL if the text is no valid hex.
     */
    public static byte @Nullable [] decodeHex(@NotNull String hex) {
        try {
            return HexFormat.of().parseHex(hex);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

}
