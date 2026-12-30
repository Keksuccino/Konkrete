package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.Nullable;

/**
 * The numbers that QuickTime files have for languages, where MP4 files have codes with three letters (QuickTime File Format, language code values).
 */
final class MacintoshLanguages {

    /** All codes with letters are higher. */
    static final int END = 0x400;
    /** Language tags in the order of the numbers. NULL if a number has no meaning. */
    private static final String[] TAGS = {
            "en", "fr", "de", "it", "nl", "sv", "es", "da", "pt", "no", "he", "ja", "ar", "fi", "el", "is", "mt", "tr", "hr", "zh-Hant",
            "ur", "hi", "th", "ko", "lt", "pl", "hu", "et", "lv", "se", "fo", "fa", "ru", "zh-Hans", "nl-BE", "ga", "sq", "ro", "cs", "sk",
            "sl", "yi", "sr", "mk", "bg", "uk", "be", "uz", "kk", "az", "az-Arab", "hy", "ka", "ro-MD", "ky", "tg", "tk", "mn-Mong", "mn", "ps",
            "ku", "ks", "sd", "bo", "ne", "sa", "mr", "bn", "as", "gu", "pa", "or", "ml", "kn", "ta", "te", "si", "my", "km", "lo",
            "vi", "id", "tl", "ms", "ms-Arab", "am", null, "om", "so", "sw", "rw", "rn", "ny", "mg", "eo"
    };
    /** The numbers go on here after a gap. */
    private static final int MORE_START = 128;
    private static final String[] MORE_TAGS = {
            "cy", "eu", "ca", "la", "qu", "gn", "ay", "tt", "ug", "dz", "jv"
    };

    private MacintoshLanguages() {
    }

    /**
     * @param code Less than {@link #END}.
     * @return A language tag like "de". NULL if nobody knows the language. That's also the case for 0, which means English, but it's also what programs write that don't care about languages.
     */
    @Nullable
    static String toTag(int code) {
        if (code == 0) return null;
        if (code < TAGS.length) return TAGS[code];
        int index = code - MORE_START;
        return (index >= 0 && index < MORE_TAGS.length) ? MORE_TAGS[index] : null;
    }

}
