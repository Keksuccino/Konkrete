package de.keksuccino.persephone.rendering.icon;

import de.keksuccino.persephone.rendering.DrawableColor;
import de.keksuccino.persephone.rendering.GuiShaderColor;
import de.keksuccino.persephone.rendering.font.SmoothTextRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

/**
 * An icon of an {@link IconFont}. Stays sharp at every size and GUI scale, like text in a smooth font.
 */
public final class Icon {

    private final IconFont font;
    private final String name;
    private final int codepoint;

    Icon(@NotNull IconFont font, @NotNull String name, int codepoint) {
        this.font = font;
        this.name = name;
        this.codepoint = codepoint;
    }

    @NotNull
    public IconFont getFont() {
        return this.font;
    }

    @NotNull
    public String getName() {
        return this.name;
    }

    /** The character of the font that looks like the icon. */
    public int getCodepoint() {
        return this.codepoint;
    }

    /**
     * Draws the icon in the center of the area, as big as possible without distorting it. Like textures, it gets tinted by {@link GuiShaderColor}. Nothing happens if the font can't get loaded.
     *
     * @param color in the ARGB format
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, int color) {
        this.render(graphics, x, y, width, height, color, false);
    }

    /**
     * Draws the icon in the center of the area, as big as possible without distorting it.
     *
     * @param color in the ARGB format
     * @param shadow draws a shadow like the one of text behind the icon
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, int color, boolean shadow) {
        SmoothTextRenderer.renderIcon(graphics, this.font.getFont(), this.codepoint, x, y, width, height, GuiShaderColor.apply(color), shadow);
    }

    /**
     * Draws the icon rotated, in the center of the area. It's as big as without the rotation, so its corners can reach outside of the area.
     *
     * @param color in the ARGB format
     * @param rotation in degrees, clockwise around the center of the area
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, int color, float rotation) {
        this.render(graphics, x, y, width, height, color, (rotation != 0.0F) ? IconTransform.rotate(rotation) : IconTransform.NONE, false);
    }

    /**
     * Draws the icon in the center of the area, and then moves, rotates, scales and fades it. After that, it can also reach outside of the area.
     *
     * @param color in the ARGB format
     * @param transform for example from {@link IconAnimation.Player#getTransform()}
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, int color, @NotNull IconTransform transform) {
        this.render(graphics, x, y, width, height, color, transform, false);
    }

    /**
     * Draws the icon in the center of the area, and then moves, rotates, scales and fades it. After that, it can also reach outside of the area.
     *
     * @param color in the ARGB format
     * @param transform for example from {@link IconAnimation.Player#getTransform()}
     * @param shadow draws a shadow like the one of text behind the icon
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, int color, @NotNull IconTransform transform, boolean shadow) {
        if (transform == IconTransform.NONE) {
            this.render(graphics, x, y, width, height, color, shadow);
            return;
        }
        graphics.pose().pushMatrix();
        transform.applyTo(graphics.pose(), x + (width / 2.0F), y + (height / 2.0F));
        this.render(graphics, x, y, width, height, DrawableColor.multiplyOpacity(color, transform.opacity()), shadow);
        graphics.pose().popMatrix();
    }

    /**
     * Creates text that consists of the icon, for example to put it in front of the label of a button. It works in all texts that get drawn with a {@link de.keksuccino.persephone.rendering.font.SmoothFont}, as big as the
     * letters around it and in the same color. Things can get appended to it, and get the normal font.
     *
     * <p>Minecraft's own font only shows icons if there is a font definition for {@link IconFont#getStyleId()} in the assets. The ones that come with Persephone have none, because Minecraft would load all of their icons every time the
     * game starts, also if nothing uses them.</p>
     *
     * @throws IllegalStateException if the font has no style ID
     */
    @NotNull
    public MutableComponent toComponent() {
        Identifier styleId = this.font.getStyleId();
        if (styleId == null) throw new IllegalStateException("The icon font needs a style ID to work in text, see IconFont.Builder#styleId");
        // The icon font must not be the font of the outer component, because everything that gets appended would inherit it
        return Component.empty().append(Component.literal(Character.toString(this.codepoint)).setStyle(Style.EMPTY.withFont(new FontDescription.Resource(styleId))));
    }

    @Override
    @NotNull
    public String toString() {
        return this.name;
    }

}
