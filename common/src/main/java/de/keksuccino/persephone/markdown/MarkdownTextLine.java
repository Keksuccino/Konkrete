package de.keksuccino.persephone.markdown;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A line of the text the way it shows, so a line of the text that wraps is several of them.
 */
final class MarkdownTextLine {

    final MarkdownRenderer renderer;
    /** Never empty after {@link #prepare()}, except for the only line of a text without content. */
    final List<MarkdownTextFragment> fragments = new ArrayList<>();
    float offsetX;
    float offsetY;
    /** The X offset the layout gave the line. {@link #offsetX} can differ from it, because centered lines get snapped to the pixel grid when they render. */
    float layoutOffsetX;
    /** The position of the line in the lines of its renderer. Set by the layout. */
    int index = 0;
    float lineWidth;
    float lineHeight;
    /** The space the line keeps free above and below its fragments, like the padding of a panel that starts or ends in the line. Both are part of the line height. */
    float paddingTop;
    private float paddingBottom;
    /** TRUE for a blank line that takes no space, because the style makes it nothing but the end of the block in front of it. Set by the layout. */
    boolean collapsed = false;

    // What the fragments make of the line, set by prepare()
    @NotNull
    MarkdownAlignment alignment = MarkdownAlignment.LEFT;
    @NotNull
    MarkdownBlockType blockType = MarkdownBlockType.PARAGRAPH;
    boolean containsImages = false;
    boolean startsListItem = false;
    /** The number of the numbered list item that starts in this line, the way it got typed. NULL if no such item does. */
    @Nullable
    Component listNumber = null;
    /** The width of the number, in pixels of text at its normal size. */
    float listNumberWidth;

    MarkdownTextLine(@NotNull MarkdownRenderer renderer) {
        this.renderer = renderer;
    }

    /**
     * Connects the fragments with this line, finds out from them what kind of line it is, and measures it. Also marks which fragments start and end the line, because that changes their sizes.
     *
     * <p>Call this when the line has all of its fragments. If the layout split its last fragment because the text goes on in the next line, the next piece has to exist already. Otherwise, the piece
     * in this line would count as the end of the whole text and get the wrong size.</p>
     */
    void prepare() {
        for (MarkdownTextFragment fragment : this.fragments) {
            fragment.line = this;
            fragment.startOfRenderLine = false;
            fragment.autoLineBreakAfter = false;
            if ((fragment.image != null) || ((fragment.table != null) && fragment.table.containsImages)) this.containsImages = true;
        }
        if (!this.fragments.isEmpty()) {
            MarkdownTextFragment first = this.fragments.getFirst();
            MarkdownTextFragment last = this.fragments.getLast();
            this.alignment = first.alignment;
            this.startsListItem = first.listItemStart;
            first.startOfRenderLine = true;
            last.autoLineBreakAfter = !last.naturalLineBreakAfter && (last.table == null);
        }
        this.blockType = MarkdownBlockType.of(this);
        MarkdownListMarkerPainter.prepareNumber(this);
        if (this.blockType == MarkdownBlockType.IMAGE) {
            switch (this.renderer.style.imageAlignment.get()) {
                case LEFT -> this.alignment = MarkdownAlignment.LEFT;
                case CENTER -> this.alignment = MarkdownAlignment.CENTERED;
                case RIGHT -> this.alignment = MarkdownAlignment.RIGHT;
                default -> {
                    // The image is where the text around it is
                }
            }
        }
        this.updateSize();
    }

    /**
     * Measures the line again.<br>
     * The size of a line gets used for the real size of the text, the position of every following line and the lookup of visible lines,
     * and measuring it walks all of its fragments, so the line keeps its size until this gets called.
     * It has to get called after anything changed that the render size of one of its fragments depends on.
     */
    void updateSize() {
        float width = 0.0F;
        float height = 0.0F;
        for (MarkdownTextFragment fragment : this.fragments) {
            if (fragment.image != null) MarkdownImagePainter.measure(this.renderer, fragment.image);
            if (fragment.table != null) MarkdownTablePainter.measure(this.renderer, fragment.table);
            width += fragment.getRenderWidth();
            height = Math.max(height, fragment.getRenderHeight());
        }
        this.paddingTop = 0.0F;
        this.paddingBottom = 0.0F;
        if (!this.fragments.isEmpty()) {
            MarkdownTextFragment last = this.fragments.getLast();
            if (last.text.endsWith(" ")) width -= this.renderer.layout.getSpaceWidth() * last.getScale();
            this.updatePadding(this.fragments.getFirst());
        }
        this.lineWidth = Math.max(0.0F, width);
        this.lineHeight = this.paddingTop + height + this.paddingBottom;
    }

    private void updatePadding(@NotNull MarkdownTextFragment first) {
        if (first.headlineLevel != 0) this.paddingBottom += MarkdownHeadlinePainter.getLinePaddingBottom(this);
        if (first.quote != null) {
            // The panel of a quote has its padding above the first and below the last line of the quote
            if (first.isInRenderLineOf(first.quote.getStart())) this.paddingTop += MarkdownQuotePainter.getPaddingTop(this.renderer);
            if (first.isInRenderLineOf(first.quote.getEnd())) {
                this.paddingBottom += MarkdownQuotePainter.getPaddingBottom(this.renderer);
            } else if (first.calloutMarker) {
                // The label of a callout keeps a bit more distance to the text below it than lines keep to each other
                this.paddingBottom += this.renderer.scaling.sized(this.renderer.style.calloutHeaderGap.get());
            }
        }
        if ((first.code != null) && first.code.block) {
            // The panel of a code block has its padding above the first and below the last line of the block
            if (first.isInRenderLineOf(first.code.getStart())) this.paddingTop += MarkdownCodePainter.getBlockPaddingVertical(this.renderer);
            if (first.isInRenderLineOf(first.code.getEnd())) this.paddingBottom += MarkdownCodePainter.getBlockPaddingVertical(this.renderer);
        }
    }

    /**
     * Gives the fragments their positions, for where the renderer is right now.
     */
    void positionFragments() {
        float x = this.renderer.x + this.offsetX;
        float y = this.getRenderY();
        for (MarkdownTextFragment fragment : this.fragments) {
            fragment.x = x;
            fragment.y = y;
            x += fragment.getRenderWidth();
            if (fragment.table != null) MarkdownTablePainter.positionCells(fragment, fragment.table);
        }
    }

    /**
     * {@link #positionFragments()} has to run before this.
     */
    void render(@NotNull GuiGraphicsExtractor graphics) {
        if (this.fragments.isEmpty()) return;
        MarkdownTextFragment first = this.fragments.getFirst();
        // A quote can hold a code block, so its panel comes first
        if ((first.quote != null) && this.drawsQuotePanel(first.quote)) MarkdownQuotePainter.render(graphics, this);
        if ((this.blockType == MarkdownBlockType.CODE_BLOCK) && this.drawsCodeBlockPanel(first.code)) MarkdownCodePainter.renderBlock(graphics, this);
        for (int i = 0; i < this.fragments.size(); i++) {
            MarkdownCodePainter.renderInline(graphics, this.fragments, i);
            this.fragments.get(i).render(graphics);
            // What decorates the line as a whole comes right behind the text of its first fragment, so the text of all others ends up on top of it
            if (i == 0) this.renderDecorations(graphics, first);
        }
    }

    /**
     * The panel of a code block gets drawn once per frame, before the text of the block: by the first line of the block,
     * or, when that one is outside the visible range, by the first line of the block that is inside of it.
     */
    private boolean drawsCodeBlockPanel(@NotNull MarkdownCodeContext code) {
        if (code.getStart().line == this) return true;
        MarkdownTextLine previousLine = this.getPreviousLine();
        return (previousLine != null) && !previousLine.isVisible() && (previousLine.fragments.getLast().code == code);
    }

    /**
     * The panel and the bar of a quote get drawn once per frame, before the text of the quote: by the first line of the quote,
     * or, when that one is outside the visible range, by the first line of the quote that is inside of it.
     */
    private boolean drawsQuotePanel(@NotNull MarkdownQuoteContext quote) {
        MarkdownTextLine startLine = quote.getStart().line;
        if ((startLine == null) || (startLine == this)) return true;
        // A table inside a quote is no part of it, so the last line of the quote in front of this one can be further up
        MarkdownTextLine previousLine = this.getPreviousLine();
        while ((previousLine != null) && (previousLine.index > startLine.index) && (previousLine.fragments.getFirst().quote != quote)) {
            previousLine = previousLine.getPreviousLine();
        }
        return (previousLine != null) && !previousLine.isVisible() && (previousLine.fragments.getFirst().quote == quote);
    }

    private void renderDecorations(@NotNull GuiGraphicsExtractor graphics, @NotNull MarkdownTextFragment first) {
        if ((first.listLevel > 0) && first.listItemStart) MarkdownListMarkerPainter.render(graphics, this);
        if (first.headlineLevel != 0) MarkdownHeadlinePainter.render(graphics, this);
    }

    /**
     * Returns the Y position of the line for where the renderer is right now.<br>
     * The fragments of a line only get this position when the line renders, so this is the position to use for lines that can be outside the visible range.
     */
    float getRenderY() {
        return this.renderer.scaling.snapY(this.renderer.y + this.offsetY);
    }

    @Nullable
    MarkdownTextLine getPreviousLine() {
        return (this.index > 0) ? this.renderer.lines.get(this.index - 1) : null;
    }

    /**
     * Returns if the line is inside the visible vertical range of its renderer, which means that it renders.
     */
    boolean isVisible() {
        return this.renderer.layout.isLineVisible(this);
    }

    /**
     * Code blocks always are on the left.
     */
    boolean isAlignmentAllowed(@NotNull MarkdownAlignment alignment) {
        return (alignment == MarkdownAlignment.LEFT) || (this.blockType != MarkdownBlockType.CODE_BLOCK);
    }

}
