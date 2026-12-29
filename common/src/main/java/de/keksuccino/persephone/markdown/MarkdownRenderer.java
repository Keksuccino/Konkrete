package de.keksuccino.persephone.markdown;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import de.keksuccino.persephone.markdown.style.MarkdownLook;
import de.keksuccino.persephone.markdown.style.MarkdownStyle;
import de.keksuccino.persephone.markdown.style.MarkdownStyleOption;
import de.keksuccino.persephone.rendering.DrawableColor;
import de.keksuccino.persephone.rendering.widget.NavigableWidget;
import de.keksuccino.persephone.text.TextCase;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.input.MouseButtonEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Shows Markdown text with headlines, lists, quotes, code, tables, images, links and more. {@link MarkdownParser} lists the whole syntax, and {@link MarkdownStyle} everything that can look different.
 *
 * <pre>{@code
 * private final MarkdownRenderer changelog = new MarkdownRenderer()
 *         .setText("# Version 2.0\n- Added **cats**\n- Fixed [this bug](https://example.com/issues/5)")
 *         .setExtensions(MarkdownExtensions.ALL);
 *
 * // In Screen#init()
 * this.changelog.setPosition(20, 20).setWidth(this.width - 40);
 * this.addRenderableWidget(this.changelog);
 *
 * // Everything below the text
 * float y = this.changelog.getY() + this.changelog.getHeight() + 10;
 * }</pre>
 *
 * <ul>
 *     <li>For long texts, {@link ScrollableMarkdownRenderer} has scroll bars and can do the rest of the work.</li>
 *     <li>Besides real line breaks, {@code %n%} and a typed {@code \n} (a backslash and an "n") start new lines, no matter where they are. That's useful for texts that have to fit into a single line, like in a text field or
 *     a config file. {@link MarkdownParser} only knows real line breaks.</li>
 *     <li>Only {@link #setTextWithPlaceholders(String)} replaces placeholders. Never use it for texts from other players or servers, because placeholders can read private things.</li>
 *     <li>Setters are cheap. The work happens once, the next time the text gets rendered or someone asks for its size, and only the outdated parts of it. Texts can change in every frame.</li>
 *     <li>Only works in the main thread. To only read Markdown text, without rendering it, use {@link MarkdownParser}, which works everywhere.</li>
 * </ul>
 */
public final class MarkdownRenderer implements Renderable, GuiEventListener, NarratableEntry, NavigableWidget {

    /** Longer texts get replaced by an error message, because at some point even the fastest renderer would freeze the game. */
    public static final int MAX_TEXT_LENGTH = 500_000;
    /** What {@link GuiGraphicsExtractor#mouseX()} and {@link GuiGraphicsExtractor#mouseY()} are if the mouse is somewhere else. */
    private static final int NO_MOUSE = -1;

    float x = 0.0F;
    float y = 0.0F;
    float wrapWidth = 0.0F;
    boolean lineWrapping = true;
    float textScale = 1.0F;
    float opacity = 1.0F;
    /** The size of the text itself, with its padding. Set by the layout. */
    float contentWidth = 0.0F;
    float contentHeight = 0.0F;
    float visibleTop = Float.NEGATIVE_INFINITY;
    float visibleBottom = Float.POSITIVE_INFINITY;
    @NotNull
    MarkdownEventHandler eventHandler = MarkdownEventHandler.DEFAULT;
    /** Counts the changes of the style that the components of fragments get built from without the fragments knowing. Fragments cache their component per version. */
    int fragmentStyleVersion = 0;
    final MarkdownStyle style = new MarkdownStyle(this::onStyleChanged);
    final List<MarkdownTextFragment> fragments = new ArrayList<>();
    final List<MarkdownTextLine> lines = new ArrayList<>();
    final MarkdownTextFont textFont = new MarkdownTextFont(this);
    final MarkdownTextWidthCache textWidthCache = new MarkdownTextWidthCache(this);
    final MarkdownScaling scaling = new MarkdownScaling(this);
    final MarkdownLayout layout = new MarkdownLayout(this);

    private final MarkdownTextSource source = new MarkdownTextSource();
    final MarkdownInteractions interactions = new MarkdownInteractions(this);
    private final MarkdownLinePositions linePositions = new MarkdownLinePositions(this);
    final List<MarkdownImage> images = new ArrayList<>();
    @NotNull
    private MarkdownExtensions extensions = MarkdownExtensions.NONE;
    private boolean markdownEnabled = true;
    @Nullable
    private TextCase textCase = null;
    @NotNull
    private MarkdownImageLoader imageLoader = MarkdownImageLoader.DEFAULT;
    /**
     * The fragments are outdated, because the text, the way it gets parsed or the way its words get measured changed.
     * Parsing makes new fragments, so a parse always is followed by a layout.
     */
    private boolean parseNeeded = true;
    /**
     * The lines are outdated, because something changed that decides where lines wrap, or how big and where lines and fragments are,
     * like the width, a scale, a spacing or an indent.
     */
    private boolean layoutNeeded = true;
    private boolean refreshing = false;

    // ---------------------------------------- Text ----------------------------------------

    /**
     * Shows a fixed text without replacing placeholders.
     */
    @NotNull
    public MarkdownRenderer setText(@NotNull String text) {
        this.source.setText(text);
        return this;
    }

    /**
     * Shows a text that can change at any time.
     *
     * @param text gets called at the start of every frame. If the text didn't change, it's faster to return the same object again, because then the renderer doesn't have to compare it.
     */
    @NotNull
    public MarkdownRenderer setText(@NotNull Supplier<String> text) {
        this.source.setSupplier(text);
        return this;
    }

    /**
     * Shows a text with placeholders and {@code $$variable} references, which always have their current values.
     *
     * @see de.keksuccino.persephone.placeholder.PlaceholderParser
     */
    @NotNull
    public MarkdownRenderer setTextWithPlaceholders(@NotNull String text) {
        this.source.setTextWithPlaceholders(text);
        return this;
    }

    /**
     * Returns the current text. Placeholders are already replaced.
     */
    @NotNull
    public String getText() {
        return this.source.getText();
    }

    /**
     * Sets which optional parts of the syntax work. None of them do by default.
     */
    @NotNull
    public MarkdownRenderer setExtensions(@NotNull MarkdownExtensions extensions) {
        if (!this.extensions.equals(Objects.requireNonNull(extensions))) {
            this.extensions = extensions;
            this.parseNeeded = true;
        }
        return this;
    }

    @NotNull
    public MarkdownExtensions getExtensions() {
        return this.extensions;
    }

    /**
     * Turns Markdown off, so the text shows as it is. Formatting codes like {@code §a} and {@code &l} still work.
     */
    @NotNull
    public MarkdownRenderer setMarkdownEnabled(boolean enabled) {
        if (this.markdownEnabled != enabled) {
            this.markdownEnabled = enabled;
            this.parseNeeded = true;
        }
        return this;
    }

    public boolean isMarkdownEnabled() {
        return this.markdownEnabled;
    }

    /**
     * Sets if every {@code <br>} disappears, which texts from web pages often have in front of their real line breaks. This is on by default.
     */
    @NotNull
    public MarkdownRenderer setRemoveHtmlBreaks(boolean removeHtmlBreaks) {
        this.source.setRemoveHtmlBreaks(removeHtmlBreaks);
        return this;
    }

    public boolean isRemovingHtmlBreaks() {
        return this.source.isRemovingHtmlBreaks();
    }

    // ---------------------------------------- Look ----------------------------------------

    /**
     * Returns the style, which has an option for everything that decides how the text looks.
     */
    @NotNull
    public MarkdownStyle getStyle() {
        return this.style;
    }

    /**
     * Changes all options of the {@linkplain #getStyle() style} to the ones of the look.
     */
    @NotNull
    public MarkdownRenderer applyLook(@NotNull MarkdownLook look) {
        this.style.applyLook(look);
        return this;
    }

    /**
     * Marks what a change of the style made outdated.
     */
    private void onStyleChanged(@NotNull MarkdownStyleOption.Impact impact) {
        switch (impact) {
            case PARSE -> this.parseNeeded = true;
            case LAYOUT -> this.layoutNeeded = true;
            case COMPONENTS -> this.fragmentStyleVersion++;
            case DRAW -> {
                // The next frame draws with the new value
            }
        }
    }

    @NotNull
    public MarkdownRenderer setFont(@NotNull MarkdownFont font) {
        Objects.requireNonNull(font);
        return this.setFont(() -> font);
    }

    /**
     * Uses a font that can change at any time, for example because the user can choose it.
     *
     * @param font gets called in every frame
     */
    @NotNull
    public MarkdownRenderer setFont(@NotNull Supplier<MarkdownFont> font) {
        this.textFont.setSource(font);
        return this;
    }

    /**
     * Sets how much bigger or smaller everything is. 1 by default.
     */
    @NotNull
    public MarkdownRenderer setTextScale(float scale) {
        if (this.textScale != scale) {
            this.textScale = scale;
            this.layoutNeeded = true;
        }
        return this;
    }

    public float getTextScale() {
        return this.textScale;
    }

    /**
     * Shows the whole text in upper or lower case.
     *
     * @param textCase {@link TextCase#UPPER}, {@link TextCase#LOWER}, or NULL to show the text as it is
     * @throws IllegalArgumentException for all other cases, because they would need whole sentences, and the renderer only knows words
     */
    @NotNull
    public MarkdownRenderer setTextCase(@Nullable TextCase textCase) {
        if ((textCase != null) && (textCase != TextCase.UPPER) && (textCase != TextCase.LOWER)) throw new IllegalArgumentException("Markdown only supports upper and lower case: " + textCase);
        if (this.textCase != textCase) {
            this.textCase = textCase;
            // Fragments measure their text in the case it gets rendered in
            this.parseNeeded = true;
        }
        return this;
    }

    @Nullable
    public TextCase getTextCase() {
        return this.textCase;
    }

    @NotNull
    String applyTextCase(@NotNull String text) {
        return (this.textCase != null) ? this.textCase.convert(text) : text;
    }

    /**
     * @param opacity from 0 to 1
     */
    @NotNull
    public MarkdownRenderer setOpacity(float opacity) {
        this.opacity = Math.clamp(opacity, 0.0F, 1.0F);
        return this;
    }

    public float getOpacity() {
        return this.opacity;
    }

    int applyOpacity(int argb) {
        return DrawableColor.multiplyOpacity(argb, this.opacity);
    }

    int getRenderColor(@NotNull MarkdownStyleOption.ColorOption color) {
        return this.applyOpacity(color.argb());
    }

    /**
     * Sets where the images of the text come from. By default, that's the web, resource packs, and files in the game directory and the default Minecraft directory, see {@link MarkdownImageLoader#DEFAULT}.
     */
    @NotNull
    public MarkdownRenderer setImageLoader(@NotNull MarkdownImageLoader imageLoader) {
        this.imageLoader = Objects.requireNonNull(imageLoader);
        return this;
    }

    // ---------------------------------------- Position and Size ----------------------------------------

    @NotNull
    public MarkdownRenderer setPosition(float x, float y) {
        this.x = x;
        this.y = y;
        return this;
    }

    public float getX() {
        return this.x;
    }

    public float getY() {
        return this.y;
    }

    /**
     * Sets the width at which lines wrap. This includes the {@linkplain MarkdownStyle#padding padding} on both sides. The text still gets wider than this if something can't wrap, like a long word or a table.
     */
    @NotNull
    public MarkdownRenderer setWidth(float width) {
        if (this.wrapWidth != width) {
            this.wrapWidth = width;
            this.layoutNeeded = true;
        }
        return this;
    }

    /**
     * Returns the width the text takes, which is never smaller than the one from {@link #setWidth(float)}.
     */
    public float getWidth() {
        this.refresh(false);
        return this.getMeasuredWidth();
    }

    /**
     * Returns the width the text really needs, with its padding. This is smaller than {@link #getWidth()} if all lines are short, which helps to make boxes around texts as small as possible.
     */
    public float getContentWidth() {
        this.refresh(false);
        return this.contentWidth;
    }

    public float getHeight() {
        this.refresh(false);
        return this.contentHeight;
    }

    /**
     * Returns {@link #getWidth()} without bringing the layout up to date, which is what the layout itself and the painters need.
     */
    float getMeasuredWidth() {
        return Math.max(this.contentWidth, this.wrapWidth);
    }

    /**
     * Sets if lines wrap at the {@linkplain #setWidth(float) width}. This is on by default.
     */
    @NotNull
    public MarkdownRenderer setLineWrapping(boolean enabled) {
        if (this.lineWrapping != enabled) {
            this.lineWrapping = enabled;
            this.layoutNeeded = true;
        }
        return this;
    }

    public boolean isLineWrapping() {
        return this.lineWrapping;
    }

    /**
     * Tells the renderer which vertical range is visible, in the same coordinates as its Y position. Lines outside of it don't get rendered, which makes long texts much faster.
     * Whatever clips the text, like a scroll area, should set this before every frame. Everything is visible by default.
     */
    @NotNull
    public MarkdownRenderer setVisibleVerticalRange(float top, float bottom) {
        this.visibleTop = top;
        this.visibleBottom = bottom;
        return this;
    }

    /**
     * Returns where the lines of the text are, for whatever scrolls the text to one of them.
     */
    @NotNull
    public MarkdownLinePositions getLinePositions() {
        return this.linePositions;
    }

    // ---------------------------------------- Rendering ----------------------------------------

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        boolean noMouse = (mouseX == NO_MOUSE) && (mouseY == NO_MOUSE);
        this.extractRenderState(graphics, noMouse ? Integer.MIN_VALUE : mouseX, noMouse ? Integer.MIN_VALUE : mouseY);
    }

    /**
     * Like {@link #extractRenderState(GuiGraphicsExtractor)}, for code that knows better where the mouse is, for example because it rotated the pose.
     */
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        this.scaling.updatePose(graphics.pose());
        this.refresh(true);
        this.layout.updateVisibleLines();
        // A link gets hovered as a whole, so this has to be known for all of its parts before the first one gets drawn
        boolean overLink = false;
        for (int i = this.layout.firstVisibleLine; i < this.layout.visibleLinesEnd; i++) {
            MarkdownTextLine line = this.lines.get(i);
            if (!this.layout.isLineVisible(line)) continue;
            line.offsetX = this.scaling.lineOffsetX(line);
            line.positionFragments();
            if (this.interactions.updateHovered(line.fragments, mouseX, mouseY)) overLink = true;
        }
        if (overLink) graphics.requestCursor(CursorTypes.POINTING_HAND);
        for (int i = this.layout.firstVisibleLine; i < this.layout.visibleLinesEnd; i++) {
            MarkdownTextLine line = this.lines.get(i);
            if (this.layout.isLineVisible(line)) line.render(graphics);
        }
        // Runs code of others, which can change the text, so it has to come last
        this.interactions.updateHoverEvents();
    }

    /**
     * Brings the fragments, the lines and the size of the text up to date.<br>
     * Setters only mark what they make outdated ({@link #parseNeeded}, {@link #layoutNeeded}), so any number of changes costs at most one
     * parse and one layout. That work happens here, the next time the result is needed: at the start of a frame and when someone asks for the size.
     *
     * @param startOfFrame Everything that can change on its own gets checked once per frame, not for every size query.
     */
    void refresh(boolean startOfFrame) {
        // The text can come from code of others, which can ask for the size of this renderer. That must not start another refresh.
        if (this.refreshing) return;
        // Fonts can finish loading at any time, and everything has another size after that
        if (this.textFont.update()) {
            this.textWidthCache.clear();
            this.parseNeeded = true;
        }
        if (!startOfFrame && !this.parseNeeded && !this.layoutNeeded && !this.source.isOutdated()) return;
        this.refreshing = true;
        try {
            if ((startOfFrame || this.source.isOutdated()) && this.source.update()) this.parseNeeded = true;
            if (startOfFrame) {
                MarkdownStyleOption.Impact impact = this.style.updateFollowedColors();
                if (impact != null) this.onStyleChanged(impact);
            }
            if (this.scaling.updateRenderScale()) this.layoutNeeded = true;
            if (this.parseNeeded) {
                this.parseNeeded = false;
                this.layoutNeeded = true;
                this.rebuildFragments();
            }
            boolean imagesChanged = this.updateImages();
            if (this.layoutNeeded) {
                this.layoutNeeded = false;
                this.layout.rebuildLines();
            } else if (imagesChanged) {
                this.layout.updateMetrics();
            }
        } finally {
            this.refreshing = false;
        }
    }

    private void rebuildFragments() {
        this.fragments.clear();
        this.images.clear();
        this.textFont.forgetMetrics();
        this.fragments.addAll(MarkdownFragmentParser.parse(this.source.getParsedText(), this.markdownEnabled, this.extensions));
        this.textWidthCache.beginParse();
        try {
            for (MarkdownTextFragment fragment : this.fragments) fragment.attach(this);
        } finally {
            this.textWidthCache.endParse();
        }
        this.interactions.collect(this.fragments);
    }

    /**
     * @return If one of the images has another size now.
     */
    private boolean updateImages() {
        boolean changed = false;
        for (int i = 0; i < this.images.size(); i++) {
            if (this.images.get(i).update(this.imageLoader)) changed = true;
        }
        return changed;
    }

    // ---------------------------------------- Input ----------------------------------------

    /**
     * Sets what happens when someone clicks links or uses the click and hover events of the text. By default, links open in the browser.
     */
    @NotNull
    public MarkdownRenderer setEventHandler(@NotNull MarkdownEventHandler eventHandler) {
        this.eventHandler = Objects.requireNonNull(eventHandler);
        return this;
    }

    /**
     * Returns if there is a link or text with a click event at the given position. Only finds the ones inside of the {@linkplain #setVisibleVerticalRange(float, float) visible range}.
     */
    public boolean isClickableAt(double x, double y) {
        return this.interactions.getClickableLinkAt(x, y) != null;
    }

    /**
     * Only takes clicks with the left mouse button on something {@linkplain #isClickableAt(double, double) clickable}.
     */
    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        MarkdownLink link = event.isLeftMouse() ? this.interactions.getClickableLinkAt(event.x(), event.y()) : null;
        if (link == null) return false;
        this.interactions.click(link);
        return true;
    }

    /**
     * Only counts the parts of the text that are {@linkplain #isClickableAt(double, double) clickable}, so widgets behind the rest of the text still work.
     */
    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return this.isClickableAt(mouseX, mouseY);
    }

    /**
     * Makes the text forget that the mouse was over it. That's only needed if the text doesn't get rendered for a while, because rendering it updates this.
     */
    public void resetHovered() {
        this.interactions.resetHovered(this.fragments);
        this.layout.resetHoveredPieces();
    }

    /**
     * Markdown texts can't get focused.
     */
    @Override
    public void setFocused(boolean focused) {
    }

    @Override
    public boolean isFocused() {
        return false;
    }

    /**
     * Always FALSE, so clicking a link doesn't take the focus away from other widgets, like text fields.
     */
    @Override
    public boolean isFocusable() {
        return false;
    }

    /**
     * @throws RuntimeException Always, because Markdown texts can't get focused.
     */
    @Override
    public void setFocusable(boolean focusable) {
        throw new RuntimeException("MarkdownRenderers are not focusable!");
    }

    /**
     * Always FALSE, because Markdown texts can't get focused.
     */
    @Override
    public boolean isNavigable() {
        return false;
    }

    /**
     * @throws RuntimeException Always, because the keyboard never can reach Markdown texts.
     */
    @Override
    public void setNavigable(boolean navigable) {
        throw new RuntimeException("MarkdownRenderers are not navigable!");
    }

    @Override
    @NotNull
    public NarrationPriority narrationPriority(@NotNull NarrationTrigger trigger) {
        return NarrationPriority.NONE;
    }

    @Override
    public void updateNarration(@NotNull NarrationElementOutput output) {
    }

}
