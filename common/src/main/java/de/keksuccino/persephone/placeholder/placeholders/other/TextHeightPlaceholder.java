package de.keksuccino.persephone.placeholder.placeholders.other;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.IntSupplier;

/**
 * The height of a text in GUI units. Only its line breaks matter, because it doesn't get wrapped.
 */
public final class TextHeightPlaceholder extends BuiltInPlaceholder {

    private static final Parameter TEXT = SharedParameters.text("This is an example text.%n%And this is its second line.");
    /** The line break of texts that have to fit in one line. */
    private static final String WRITTEN_LINE_BREAK = "%n%";

    private final IntSupplier lineHeight;

    public TextHeightPlaceholder() {
        this(() -> Minecraft.getInstance().font.lineHeight);
    }

    TextHeightPlaceholder(@NotNull IntSupplier lineHeight) {
        super("text_height", Category.GUI, PlaceholderAvailability.EVERYWHERE, TEXT);
        this.lineHeight = lineHeight;
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue(TEXT);
        return (text != null) ? Integer.toString(countLines(text) * this.lineHeight.getAsInt()) : null;
    }

    /**
     * Counts all kinds of real line breaks, and the written ones of texts that have to fit in one line: {@code %n%} and the two characters {@code \n}.
     *
     * @return 0 for an empty text. Line breaks at the end start a new line too.
     */
    static int countLines(@NotNull String text) {
        int length = text.length();
        if (length == 0) return 0;
        int lines = 1;
        for (int i = 0; i < length; i++) {
            switch (text.charAt(i)) {
                case '\n' -> lines++;
                case '\r' -> {
                    lines++;
                    if (text.startsWith("\n", i + 1)) i++;
                }
                case '\\' -> {
                    if (text.startsWith("n", i + 1)) {
                        lines++;
                        i++;
                    }
                }
                case '%' -> {
                    if (text.startsWith(WRITTEN_LINE_BREAK, i)) {
                        lines++;
                        i += WRITTEN_LINE_BREAK.length() - 1;
                    }
                }
                default -> {
                }
            }
        }
        return lines;
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
