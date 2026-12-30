package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.player.VideoPlayerState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.NotNull;
import java.util.Locale;

/**
 * Turns the values of videos into text that people can read.
 */
final class VideoTexts {

    private static final String KEY = "persephone.debug.video.";
    private static final long MILLIS_PER_HOUR = 3_600_000L;
    private static final long MILLIS_PER_MINUTE = 60_000L;

    private VideoTexts() {
    }

    /**
     * @return Like "1:05.250", or "1:02:05.250" for times of at least an hour.
     */
    @NotNull
    static String formatTime(double seconds) {
        if (!Double.isFinite(seconds)) return "?";
        long millis = Math.round(Math.abs(seconds) * 1000.0D);
        long hours = millis / MILLIS_PER_HOUR;
        long minutes = (millis % MILLIS_PER_HOUR) / MILLIS_PER_MINUTE;
        double rest = (millis % MILLIS_PER_MINUTE) / 1000.0D;
        String sign = ((seconds < 0.0D) && (millis > 0L)) ? "-" : "";
        return sign + ((hours > 0L) ? String.format(Locale.ROOT, "%d:%02d:%06.3f", hours, minutes, rest) : String.format(Locale.ROOT, "%d:%06.3f", minutes, rest));
    }

    /**
     * A label with its value behind it.
     */
    @NotNull
    static MutableComponent line(@NotNull Component label, @NotNull Component value) {
        return Component.translatable(KEY + "line", label.copy().withStyle(ChatFormatting.GRAY), value);
    }

    /**
     * @param name The last part of the translation key of the label.
     */
    @NotNull
    static MutableComponent line(@NotNull String name, @NotNull Component value) {
        return line(Component.translatable(KEY + "info." + name), value);
    }

    @NotNull
    static MutableComponent line(@NotNull String name, @NotNull String value) {
        return line(name, Component.literal(value));
    }

    @NotNull
    static MutableComponent getState(@NotNull VideoPlayerState state) {
        return getName("state", state);
    }

    /**
     * @param group The part of the translation key in front of the lowercase name of the value.
     */
    @NotNull
    static MutableComponent getName(@NotNull String group, @NotNull Enum<?> value) {
        return Component.translatable(KEY + group + "." + value.name().toLowerCase(Locale.ROOT));
    }

    @NotNull
    static Component getNotSpecified() {
        return Component.translatable(KEY + "info.not_specified");
    }

    @NotNull
    static Component getPrimaries(int primaries) {
        return getColorName(primaries, switch (primaries) {
            case 1 -> "BT.709";
            case 4 -> "BT.470 M";
            case 5 -> "BT.601 PAL";
            case 6 -> "BT.601 NTSC";
            case 7 -> "SMPTE 240M";
            case 8 -> "Film";
            case ColorInfo.PRIMARIES_BT_2020 -> "BT.2020";
            case 10 -> "CIE 1931 XYZ";
            case 11 -> "DCI-P3";
            case 12 -> "Display P3";
            case 22 -> "EBU Tech 3213";
            default -> "";
        });
    }

    @NotNull
    static Component getTransfer(int transferCharacteristics) {
        return getColorName(transferCharacteristics, switch (transferCharacteristics) {
            case 1 -> "BT.709";
            case 4 -> "Gamma 2.2";
            case 5 -> "Gamma 2.8";
            case 6 -> "BT.601";
            case 7 -> "SMPTE 240M";
            case 8 -> "Linear";
            case 9 -> "Logarithmic 100:1";
            case 10 -> "Logarithmic 316:1";
            case 11 -> "xvYCC";
            case 12 -> "BT.1361";
            case 13 -> "sRGB";
            case 14 -> "BT.2020 (10 bit)";
            case 15 -> "BT.2020 (12 bit)";
            case ColorInfo.TRANSFER_PQ -> "PQ";
            case 17 -> "SMPTE ST 428";
            case ColorInfo.TRANSFER_HLG -> "HLG";
            default -> "";
        });
    }

    @NotNull
    static Component getMatrix(int matrixCoefficients) {
        return getColorName(matrixCoefficients, switch (matrixCoefficients) {
            case 0 -> "RGB";
            case 1 -> "BT.709";
            case 4 -> "FCC";
            case 5 -> "BT.601 PAL";
            case 6 -> "BT.601 NTSC";
            case 7 -> "SMPTE 240M";
            case 8 -> "YCgCo";
            case ColorInfo.MATRIX_BT_2020 -> "BT.2020";
            case ColorInfo.MATRIX_BT_2020_CONSTANT -> "BT.2020 CL";
            case 11 -> "SMPTE ST 2085";
            case 12 -> "Chromaticity NCL";
            case 13 -> "Chromaticity CL";
            case ColorInfo.MATRIX_ICTCP -> "ICtCp";
            default -> "";
        });
    }

    /**
     * @param number The number of ITU-T H.273, which is the same in all files and codecs.
     * @param name Empty if the number has none.
     */
    @NotNull
    private static Component getColorName(int number, @NotNull String name) {
        if (number == ColorInfo.UNSPECIFIED) return getNotSpecified();
        return Component.literal(name.isEmpty() ? Integer.toString(number) : (name + " (" + number + ")"));
    }

}
