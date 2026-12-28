package de.keksuccino.persephone.text;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The visible text of a component as one string, together with its styles. That makes it possible to work with positions in the text, for example to cut it into lines.
 * Formatting codes are already converted, so they are not part of the string anymore.
 */
final class StyledText {

    private final String text;
    private final List<Style> styles;
    /** Where the text of each style starts. The first one always is 0. */
    private final int[] styleStarts;

    private StyledText(@NotNull String text, @NotNull List<Style> styles, int @NotNull [] styleStarts) {
        this.text = text;
        this.styles = styles;
        this.styleStarts = styleStarts;
    }

    @NotNull
    static StyledText of(@NotNull FormattedText formattedText) {
        StringBuilder text = new StringBuilder();
        List<Style> styles = new ArrayList<>();
        IntList starts = new IntArrayList();
        ComponentConverter.visitParts(formattedText, (style, part) -> {
            if (styles.isEmpty() || !styles.getLast().equals(style)) {
                styles.add(style);
                starts.add(text.length());
            }
            text.append(part);
        });
        return new StyledText(text.toString(), styles, starts.toIntArray());
    }

    @NotNull
    String getText() {
        return this.text;
    }

    /**
     * Creates a new component with the text from the start index to the one before the end index.
     */
    @NotNull
    MutableComponent slice(int start, int end) {
        if (start >= end) return Component.empty();
        int index = Arrays.binarySearch(this.styleStarts, start);
        // Without an exact match, the search returns the style that would come after the start
        if (index < 0) index = -index - 2;
        MutableComponent firstPart = this.createPart(index, start, end);
        if (this.getStyleEnd(index) >= end) return firstPart;
        MutableComponent slice = Component.empty().append(firstPart);
        for (index++; (index < this.styleStarts.length) && (this.styleStarts[index] < end); index++) slice.append(this.createPart(index, this.styleStarts[index], end));
        return slice;
    }

    @NotNull
    private MutableComponent createPart(int index, int start, int end) {
        return Component.literal(this.text.substring(start, Math.min(end, this.getStyleEnd(index)))).setStyle(this.styles.get(index));
    }

    private int getStyleEnd(int index) {
        return ((index + 1) < this.styleStarts.length) ? this.styleStarts[index + 1] : this.text.length();
    }

}
