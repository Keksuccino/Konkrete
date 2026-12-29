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
 * this.changelog.getStyle().textColor.set(new DrawableColor(0xFFFFE9A8));
 * this.addRenderableWidget(this.changelog);
 *
 * // In every frame, to place something below the text, because the height changes when images finish loading
 * float y = this.changelog.getY() + this.changelog.getHeight() + 10;
 * }</pre>
 *
 * <ul>
 *     <li>For long texts, {@link ScrollableMarkdownRenderer} has scroll bars, and also sets the position and the width of the text.</li>
 *     <li>Besides real line breaks, {@code %n%} and a typed {@code \n} (a backslash and an "n") start new lines, no matter where they are. That's useful for texts that have to fit into a single line, like in a text field or
 *     a config file. {@link MarkdownParser} only knows real line breaks.</li>
 *     <li><b>Texts from other players or servers</b> need other settings than the default ones. Use {@link #setImageLoader(MarkdownImageLoader)}, because web images load without asking, and
 *     {@link #setEventHandler(MarkdownEventHandler)}, because links open without asking. Never use {@link #setTextWithPlaceholders(String)} for them, because placeholders can read private
 *     things.</li>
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
    /**
     * Goes up every time an option of the style changes that is part of the cached components of the fragments, like the color of links. Fragments compare it with the version that their component got
     * built with, and build a new one if it's different.
     */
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
     * Shows a text that can change at any time. Placeholders in it stay as they are.
     *
     * @param text Gets called at the start of every frame, so it has to be fast. Must never return NULL, because that would crash the game. Use an empty text instead. If the text didn't change, it's
     *             faster to return the same object again, because then the renderer doesn't have to compare it.
     */
    @NotNull
    public MarkdownRenderer setText(@NotNull Supplier<String> text) {
        this.source.setSupplier(text);
        return this;
    }

    /**
     * Shows a text with placeholders and {@code $$variable} references, which always have their current values.
     *
     * <p><b>Never use this for texts from other players or servers</b>, because placeholders can read private things. {@link #setText(String)} leaves them as they are.</p>
     *
     * <p>Markdown in the values works like in the rest of the text, so a player name like {@code _Steve_} becomes italic. Put {@code ;;} in front of and behind the placeholder to prevent that.</p>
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
     * Turns Markdown on or off. It's on by default. Without it, headlines, bold text, links and everything else show the way they got typed.
     *
     * <p>A few things still change the text: formatting codes like {@code §a} and {@code &l} work, {@code <br>} disappears (see {@link #setRemoveHtmlBreaks(boolean)}), and {@code %n%} and a typed
     * {@code \n} start new lines. So a path like {@code C:\new} gets a line break in the middle.</p>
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
     * Sets if every {@code <br>} disappears. This is on by default, because texts from web pages often have one in front of every real line break.
     *
     * <p>It never becomes a line break. If it's the only thing between two words, the words stick together. For texts without real line breaks, replace it with {@code \n} before setting the text.
     * Only exactly {@code <br>} counts. Everything else, like {@code <br/>} and {@code <BR>}, stays visible.</p>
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
     * Returns the style, which has an option for everything that decides how the text looks. It only belongs to this renderer, and changes show up in the next frame.
     */
    @NotNull
    public MarkdownStyle getStyle() {
        return this.style;
    }

    /**
     * Gives every option of the {@linkplain #getStyle() style} the value of the look, also the ones that got changed before. So call this first, and change single options after it. New renderers have
     * {@link MarkdownLook#CLASSIC}.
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

    /**
     * Sets the font, which is {@link MarkdownFont#minecraft()} by default. {@link MarkdownFont#smooth(de.keksuccino.persephone.rendering.font.SmoothFont, float)} has smooth letters instead of pixels.
     */
    @NotNull
    public MarkdownRenderer setFont(@NotNull MarkdownFont font) {
        Objects.requireNonNull(font);
        return this.setFont(() -> font);
    }

    /**
     * Uses a font that can change at any time, for example because the user can choose it.
     *
     * @param font Gets called in every frame, and must never return NULL. It can create fonts with {@code MarkdownFont.smooth(...)} every time. Own implementations of {@link MarkdownFont} have to be
     *             equal to the last one while nothing changed, for example by being records. Otherwise, the whole text gets parsed and measured again in every frame.
     */
    @NotNull
    public MarkdownRenderer setFont(@NotNull Supplier<MarkdownFont> font) {
        this.textFont.setSource(font);
        return this;
    }

    /**
     * Sets how much bigger or smaller the text is, together with everything that belongs to it, like list markers and indents. 1 by default.
     *
     * <p>Images keep their size. The padding and most spaces between lines and blocks only grow if {@link MarkdownStyle#scaleSizesWithText} is on, which it isn't in the default look. The width from
     * {@link #setWidth(float)} stays the same too, so bigger text wraps earlier.</p>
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
     *
     * <p>For texts from other players or servers, use {@link MarkdownImageLoader#NONE} or an own loader, because the default one loads web images from every address without asking.</p>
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
     * Sets the width at which lines wrap. <b>This always has to get called</b>, because the width is 0 by default, which puts every word into its own line. A {@link ScrollableMarkdownRenderer} does
     * it on its own.
     *
     * <p>The width includes the {@linkplain MarkdownStyle#padding padding} on both sides. The text still gets wider than this if something can't wrap, like a long word or a table.</p>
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

    /**
     * Returns the height of the whole text with the padding above and below it, no matter how much of the text is visible.
     *
     * <p>To place something below the text, <b>ask for the height in every frame</b>, because it can change at any time. Images only have a small gap until they are loaded, smooth fonts load in the
     * background as well, and texts from suppliers or with placeholders can change. Asking is cheap, because nothing gets measured again while nothing changed.</p>
     */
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
     * Sets if lines wrap at the {@linkplain #setWidth(float) width}. This is on by default. Without it, the text still needs a width, because that also limits the size of images.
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
     * Tells the renderer which vertical range is visible, in the same coordinates as its Y position. Lines outside of it don't get rendered, which makes long texts much
     * faster, and their links don't react to the mouse. Whatever clips the text, like a scroll area, should set this before every frame. Everything is visible by default.
     *
     * <p>This doesn't cut anything off. Lines at the edges of the range get rendered as a whole, so the caller still needs a scissor. {@link ScrollableMarkdownRenderer} does both on its own.</p>
     */
    @NotNull
    public MarkdownRenderer setVisibleVerticalRange(float top, float bottom) {
        this.visibleTop = top;
        this.visibleBottom = bottom;
        return this;
    }

    /**
     * Returns the positions of the lines, for scrolling to a line, a headline or a found text. {@link MarkdownLinePositions} has an example.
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
     * Renders the text like {@link #extractRenderState(GuiGraphicsExtractor)}, but with another position of the mouse. Use this if the pose got moved, scaled or rotated, because the position that the
     * game knows doesn't fit to the text then.
     *
     * <p>{@link #mouseClicked(MouseButtonEvent, boolean)} and {@link #isMouseOver(double, double)} need the converted position as well. Otherwise, links light up at the right place, but clicks go to
     * the wrong one.</p>
     *
     * @param mouseX in the same coordinates as {@link #setPosition(float, float)}, or {@link Integer#MIN_VALUE} if nothing should get hovered
     * @param mouseY in the same coordinates as {@code mouseX}, also with {@link Integer#MIN_VALUE} for no mouse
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
     * Sets what happens when someone clicks links or uses the click and hover events of the text. By default, links open in the browser without asking, and events do nothing.
     */
    @NotNull
    public MarkdownRenderer setEventHandler(@NotNull MarkdownEventHandler eventHandler) {
        this.eventHandler = Objects.requireNonNull(eventHandler);
        return this;
    }

    /**
     * Returns if there is a link or text with a click event at the given position, which has to be in the same coordinates as {@link #setPosition(float, float)}. Only finds the ones inside of the
     * {@linkplain #setVisibleVerticalRange(float, float) visible range}.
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
     * Makes the text forget that the mouse was over it. Call this when the text gets hidden, for example because the user switched to another tab. Otherwise,
     * {@link MarkdownEventHandler#onTextHovered(String)} doesn't get called if the mouse is still over the same place when the text shows up again. Texts that get rendered in every frame don't need
     * this.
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
