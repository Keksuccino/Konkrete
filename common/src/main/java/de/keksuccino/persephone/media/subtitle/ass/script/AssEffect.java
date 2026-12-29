package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;

/**
 * An effect that moves an event over the screen, from the Effect field of the event. Turns off the avoiding of collisions.
 *
 * @param delay How many milliseconds it takes to move by one unit. The number from the script, which can be 0 or negative.
 * @param top For the vertical ones, the top edge of the area where the text is visible. 0 for the others.
 * @param bottom For the vertical ones, the bottom edge of the area where the text is visible. Never less than the top one. 0 for the others.
 */
public record AssEffect(@NotNull Type type, int delay, int top, int bottom) {

    private static final byte[] BANNER = "Banner;".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] SCROLL_UP = "Scroll up;".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] SCROLL_DOWN = "Scroll down;".getBytes(StandardCharsets.US_ASCII);

    /**
     * Reads the content of the field: a name and up to four numbers, separated by semicolons.
     *
     * @return NULL if the field is empty, has too few numbers, or if it's something else. Many scripts have names for their karaoke effects in there.
     */
    @Nullable
    static AssEffect parse(byte @NotNull [] data, int start, int end) {
        boolean banner = ScriptReader.startsWith(data, start, end, BANNER);
        boolean up = ScriptReader.startsWith(data, start, end, SCROLL_UP);
        if (!banner && !up && !ScriptReader.startsWith(data, start, end, SCROLL_DOWN)) return null;
        int[] numbers = new int[3];
        int count = 0;
        for (int i = start; (i < end) && (count < numbers.length); i++) {
            if (data[i] == ';') numbers[count++] = NumberReader.parseInt(data, i + 1, end, 10);
        }
        if (banner) return new AssEffect((numbers[1] != 0) ? Type.BANNER_TO_RIGHT : Type.BANNER_TO_LEFT, numbers[0], 0, 0);
        if (count < 3) return null;
        return new AssEffect(up ? Type.SCROLL_UP : Type.SCROLL_DOWN, numbers[2], Math.min(numbers[0], numbers[1]), Math.max(numbers[0], numbers[1]));
    }

    /**
     * If it moves horizontally. The others move vertically.
     */
    public boolean isBanner() {
        return (this.type == Type.BANNER_TO_LEFT) || (this.type == Type.BANNER_TO_RIGHT);
    }

    public enum Type {

        /** {@code Banner} with a direction of 0: one long line that moves from the right edge of the screen to the left. */
        BANNER_TO_LEFT,
        /** {@code Banner} with any other direction: from the left to the right. */
        BANNER_TO_RIGHT,
        /** {@code Scroll up}: from the bottom edge of the area to the top. */
        SCROLL_UP,
        /** {@code Scroll down}: from the top edge of the area to the bottom. */
        SCROLL_DOWN

    }

}
