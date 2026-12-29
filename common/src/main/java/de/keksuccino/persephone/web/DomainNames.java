package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.IDN;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Turns domains into the form that gets used for connecting: lower case and only ASCII, like {@code xn--mller-kva.de} for {@code Müller.de}.
 */
final class DomainNames {

    /** Allows underscores, because some systems use them, even though the official rules don't. Doesn't check that every part only has up to 63 characters. */
    private static final Pattern ASCII_HOST = Pattern.compile("[a-z0-9_-]++(?:\\.[a-z0-9_-]++)*+\\.?");
    private static final Pattern IP_V6_HOST = Pattern.compile("\\[[0-9a-f:.]+]");
    /** All of these count as dots in domains. */
    private static final Pattern DOTS = Pattern.compile("[.\\u3002\\uFF0E\\uFF61]");
    /**
     * Java only knows the rules of 2003, which replace or remove these characters: {@code ß}, the {@code ς} at the end of Greek words, and two invisible ones that some languages need.
     * Browsers keep them today, so {@code straße.de} and {@code strasse.de} are two different domains.
     */
    private static final Pattern MODERN_CHARACTERS = Pattern.compile("[\\u00DF\\u1E9E\\u03C2\\u200C\\u200D]");

    private DomainNames() {
    }

    /**
     * @param host A domain or IP address. IPv6 addresses need their brackets.
     * @return NULL if it isn't valid.
     */
    @Nullable
    static String toAscii(@NotNull String host) {
        String ascii = host;
        if (!host.chars().allMatch(c -> c < 128)) {
            try {
                List<String> labels = new ArrayList<>();
                for (String label : DOTS.split(host, -1)) {
                    labels.add(MODERN_CHARACTERS.matcher(label).find() ? encodeModernLabel(label) : IDN.toASCII(label, IDN.ALLOW_UNASSIGNED));
                }
                ascii = String.join(".", labels);
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
        ascii = ascii.toLowerCase(Locale.ROOT);
        if (IP_V6_HOST.matcher(ascii).matches()) return ascii;
        // Without any letter or digit, it would only be something like "..." or "-"
        return (ASCII_HOST.matcher(ascii).matches() && ascii.chars().anyMatch(Character::isLetterOrDigit)) ? ascii : null;
    }

    @NotNull
    private static String encodeModernLabel(@NotNull String label) {
        // The normal method for whole texts would turn every sigma at the end of a word into the special one
        int[] lowerCase = label.codePoints().map(Character::toLowerCase).toArray();
        int[] characters = Normalizer.normalize(new String(lowerCase, 0, lowerCase.length), Normalizer.Form.NFKC).codePoints().toArray();
        for (int character : characters) {
            if (!isAllowed(character)) throw new IllegalArgumentException("Not allowed in domains: " + Character.toString(character));
        }
        return "xn--" + encodePunycode(characters);
    }

    private static boolean isAllowed(int character) {
        if (Character.isLetterOrDigit(character) || (character == '-') || (character == 0x200C) || (character == 0x200D)) return true;
        int type = Character.getType(character);
        return (type == Character.NON_SPACING_MARK) || (type == Character.COMBINING_SPACING_MARK);
    }

    // ---------------------------------------- Punycode ----------------------------------------

    /**
     * Writes the ASCII characters first, and then the position and value of all other ones. This is the exact algorithm of RFC 3492, chapter 6.3, including its names and magic numbers.
     */
    @NotNull
    private static String encodePunycode(int @NotNull [] characters) {
        StringBuilder output = new StringBuilder();
        for (int character : characters) {
            if (character < 128) output.append((char) character);
        }
        int basicCount = output.length();
        if (basicCount > 0) output.append('-');
        int handled = basicCount;
        int current = 128;
        int delta = 0;
        int bias = 72;
        while (handled < characters.length) {
            int previous = current;
            int next = Arrays.stream(characters).filter(character -> character >= previous).min().orElseThrow();
            delta = Math.addExact(delta, Math.multiplyExact(next - current, handled + 1));
            current = next;
            for (int character : characters) {
                if (character < current) delta++;
                if (character != current) continue;
                int rest = delta;
                for (int k = 36; ; k += 36) {
                    int threshold = Math.clamp(k - bias, 1, 26);
                    if (rest < threshold) break;
                    output.append(toDigit(threshold + ((rest - threshold) % (36 - threshold))));
                    rest = (rest - threshold) / (36 - threshold);
                }
                output.append(toDigit(rest));
                bias = adaptBias(delta, handled + 1, handled == basicCount);
                delta = 0;
                handled++;
            }
            delta++;
            current++;
        }
        return output.toString();
    }

    private static char toDigit(int value) {
        return (char) ((value < 26) ? ('a' + value) : ('0' + value - 26));
    }

    private static int adaptBias(int delta, int count, boolean first) {
        int rest = first ? (delta / 700) : (delta / 2);
        rest += rest / count;
        int k = 0;
        while (rest > 455) {
            rest /= 35;
            k += 36;
        }
        return k + ((36 * rest) / (rest + 38));
    }

}
