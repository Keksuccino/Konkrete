package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.PropertyCodec;
import de.keksuccino.persephone.rendering.DrawableColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A color that is stored as text, usually as {@code #RRGGBB} or {@code #RRGGBBAA}, see {@link DrawableColor#parse(String)}. The text can contain placeholders.
 *
 * <pre>{@code
 * ColorProperty background = new ColorProperty("background", "#202020").setOptional(true);
 * if (background.hasColor()) graphics.fill(x, y, x + width, y + height, background.getDrawable().argb());
 * }</pre>
 */
public class ColorProperty extends PlaceholderProperty<String> {

    /**
     * The value of an {@link #setOptional(boolean) optional} color that got turned off. Unlike NULL, it gets saved, so the property doesn't get its default color back after loading.
     */
    public static final String NO_COLOR = "";

    private static final String FALLBACK_HEX = "#FFFFFF";

    private boolean optional;
    @Nullable
    private ParsedColor lastParsedColor;

    public ColorProperty(@NotNull String key, @Nullable String defaultHex) {
        super(key, defaultHex, PropertyCodec.STRING);
    }

    /**
     * The color as text, with all placeholders replaced. Uses the default color if there is no current one, and white if there is no default color as well.
     * This doesn't check if the text really is a color.
     */
    @NotNull
    public String getHex() {
        return this.resolveText(this.getOrElse(FALLBACK_HEX));
    }

    /**
     * The color from {@link #getHex()}, or white if that text is no color. Only reads the text again if it changed, so this is fast enough to call it every frame.
     */
    @NotNull
    public DrawableColor getDrawable() {
        String hex = this.getHex();
        ParsedColor parsed = this.lastParsedColor;
        if ((parsed == null) || !parsed.hex().equals(hex)) {
            parsed = new ParsedColor(hex, DrawableColor.parse(hex, DrawableColor.WHITE));
            this.lastParsedColor = parsed;
        }
        return parsed.color();
    }

    /**
     * Code that uses an {@link #setOptional(boolean) optional} color has to check this before it asks for the color.
     *
     * @return false if there is no text, like for {@link #NO_COLOR}
     */
    public boolean hasColor() {
        String text = this.getOrNullableDefault();
        return (text != null) && !this.resolveText(text).isBlank();
    }

    /**
     * If user interfaces should offer to use no color at all, by setting the property to {@link #NO_COLOR}.
     */
    public final boolean isOptional() {
        return this.optional;
    }

    /**
     * Lets players choose no color at all in user interfaces, which sets the property to {@link #NO_COLOR}. Code that uses the color has to check {@link #hasColor()} first then, because
     * {@link #getDrawable()} returns white if there is no color.
     */
    @NotNull
    public ColorProperty setOptional(boolean optional) {
        this.optional = optional;
        return this;
    }

    private record ParsedColor(@NotNull String hex, @NotNull DrawableColor color) {
    }

}
