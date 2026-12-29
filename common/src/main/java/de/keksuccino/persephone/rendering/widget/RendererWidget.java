package de.keksuccino.persephone.rendering.widget;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A widget that only renders something. Turns everything that can get drawn into a widget with a position and a size, for example a logo or a player:
 *
 * <pre>{@code
 * this.addRenderableWidget(new RendererWidget(20, 20, 100, 50, (graphics, mouseX, mouseY, partial, x, y, width, height, widget) -> {
 *     graphics.fill(x, y, x + width, y + height, 0xFF4080FF);
 * }));
 * }</pre>
 *
 * It never gets the focus and has no click sound and no narration. It still catches left clicks, so widgets that got added to the screen after it don't get clicked where both overlap. Set {@link #active}
 * to FALSE to let the clicks through.
 */
public class RendererWidget extends AbstractWidget implements UniqueWidget, NavigableWidget {

    /** Renders the content of this widget. */
    @NotNull
    protected RendererWidgetBody body;
    /** The identifier of this widget, see {@link UniqueWidget}. */
    @Nullable
    protected String identifier;

    /**
     * Creates a widget that renders the given body.
     *
     * @param x The X position of the widget.
     * @param y The Y position of the widget.
     * @param width The width of the widget.
     * @param height The height of the widget.
     * @param body Renders the content of the widget.
     */
    public RendererWidget(int x, int y, int width, int height, @NotNull RendererWidgetBody body) {
        super(x, y, width, height, Component.empty());
        this.body = body;
    }

    @Override
    protected void extractWidgetRenderState(@NotNull GuiGraphicsExtractor graphics) {
        this.body.extractRenderState(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks(), this.getX(), this.getY(), this.getWidth(), this.getHeight(), this);
    }

    /**
     * Does nothing, because only the body knows what it renders.
     */
    @Override
    protected void updateWidgetNarration(@NotNull NarrationElementOutput output) {
    }

    /**
     * Replaces the content of this widget.
     *
     * @param body Renders the new content.
     * @return This widget.
     */
    public RendererWidget setBody(@NotNull RendererWidgetBody body) {
        this.body = body;
        return this;
    }

    @Override
    @Nullable
    public String getWidgetIdentifier_Persephone() {
        return this.identifier;
    }

    @Override
    public RendererWidget setWidgetIdentifier_Persephone(@Nullable String identifier) {
        this.identifier = identifier;
        return this;
    }

    /**
     * @return Always FALSE.
     */
    @Override
    public boolean isFocusable() {
        return false;
    }

    /**
     * @throws RuntimeException Always, because these widgets never can get the focus.
     */
    @Override
    public void setFocusable(boolean focusable) {
        throw new RuntimeException("RendererWidgets are not focusable!");
    }

    /**
     * @return Always FALSE.
     */
    @Override
    public boolean isNavigable() {
        return false;
    }

    /**
     * @throws RuntimeException Always, because the keyboard never can reach these widgets.
     */
    @Override
    public void setNavigable(boolean navigable) {
        throw new RuntimeException("RendererWidgets are not navigable!");
    }

    /**
     * Does nothing, because these widgets have no click sound.
     */
    @Override
    public void playDownSound(@NotNull SoundManager soundManager) {
    }

    /**
     * Renders the content of a {@link RendererWidget}.
     */
    @FunctionalInterface
    public interface RendererWidgetBody {

        /**
         * Gets called in every frame while the widget is visible. The body has to apply {@link AbstractWidget#getAlpha()} on its own.
         *
         * @param graphics The graphics to render with.
         * @param mouseX The X position of the mouse.
         * @param mouseY The Y position of the mouse.
         * @param partial How many ticks passed since the last frame, for example 0.33 at 60 FPS. This isn't the progress between two ticks. That one is
         *                {@link net.minecraft.client.DeltaTracker#getGameTimeDeltaPartialTick(boolean)} of {@code graphics.deltaTracker()}.
         * @param x The X position of the widget.
         * @param y The Y position of the widget.
         * @param width The width of the widget.
         * @param height The height of the widget.
         * @param renderer The widget itself.
         */
        void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial, int x, int y, int width, int height, @NotNull RendererWidget renderer);

    }

}
