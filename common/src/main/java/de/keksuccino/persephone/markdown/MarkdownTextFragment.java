package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.style.MarkdownStyle;
import de.keksuccino.persephone.rendering.DrawableColor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The smallest part of the text that gets measured, positioned and drawn on its own: a word with the space behind it, a part of a word if its format changes inside of it, or something that is no text,
 * like an image or a table.
 *
 * <p>The {@linkplain MarkdownFragmentParser parser} fills in what the text says about the fragment, and nothing changes that later. Everything about its size and position only exists after
 * {@link #attach(MarkdownRenderer)}, and belongs to the layout of that renderer.</p>
 */
final class MarkdownTextFragment {

    // ---------------------------------------- What the Text Says ----------------------------------------

    String text;
    /** The index of the line of the parsed text the fragment starts in, starting at 0, and of the one it ends in. Both are the same for everything but a table, which holds all of its lines. */
    int sourceLine = 0;
    int lastSourceLine = 0;
    /** If the line of the text ends behind this fragment. Set by the parser. {@link #autoLineBreakAfter} is for the lines that the layout wraps. */
    boolean naturalLineBreakAfter;
    /** If a line can wrap behind this fragment. FALSE if the next fragment is a part of the same word, which just has another format. Set by the parser. */
    boolean endOfWord;
    /** If a line may break somewhere inside of the text, at a place {@link MarkdownLineBreaks} allows. */
    boolean breaksInside = false;
    boolean bold;
    boolean italic;
    boolean strikethrough;
    /** If this is the last fragment of its struck through text. */
    boolean strikethroughEnd;
    boolean underlined;
    /** If this is the last fragment of its underlined text. */
    boolean underlineEnd;
    @Nullable
    DrawableColor textColor = null;
    @Nullable
    Identifier font = null;
    MinecraftFormattingState minecraftFormatting = MinecraftFormattingState.EMPTY;
    boolean plainText = false;
    MarkdownAlignment alignment = MarkdownAlignment.LEFT;
    /** From 1 for the biggest headlines to 3 for the smallest ones. 0 if this is no headline. */
    int headlineLevel = 0;
    /** If this is the first fragment of a list item. */
    boolean listItemStart = false;
    /** From 1 to 10, on all fragments of the line a list item starts in. 0 if this is no list item. */
    int listLevel = 0;
    /** Set on the same fragments as {@link #listLevel}. */
    MarkdownListMarker listMarker = MarkdownListMarker.NONE;
    /** The number of a numbered list item exactly as it got typed, with the "." or ")" behind it. Set on the same fragments as {@link #listLevel}. */
    @Nullable
    String listNumber = null;
    /** If the list of the item has an item that starts with "+", see {@link MarkdownLists#markListsWithPlusItems(List)}. Set on the same fragments as {@link #listLevel}. */
    boolean listHasPlusItems = false;
    @Nullable
    MarkdownLink link = null;
    @Nullable
    MarkdownQuoteContext quote = null;
    /** TRUE for the empty fragment that stands for the marker line of a callout. It is the first fragment of its {@link #quote} and has its own line, so a callout without a body still has a fragment. */
    boolean calloutMarker = false;
    @Nullable
    MarkdownCodeContext code = null;
    boolean separationLine;
    /** NULL if this is no image. */
    @Nullable
    MarkdownImage image = null;
    /** NULL if this doesn't stand for a whole table. The fragments inside of its cells don't have it. */
    @Nullable
    MarkdownTableContext table = null;
    /** If this is part of a cell in the header row of a table. */
    boolean tableHeader = false;

    // ---------------------------------------- Layout ----------------------------------------

    /** Never NULL after {@link #attach(MarkdownRenderer)}. */
    MarkdownRenderer renderer;
    /** The render line this is in. NULL for fragments in the cells of tables. */
    @Nullable
    MarkdownTextLine line;
    float x;
    float y;
    float unscaledTextWidth;
    /**
     * How much of {@link #unscaledTextWidth} is the space character at the end of the text. 0 for everything but links, struck through text and underlined text.
     *
     * <p>The line below or through such a text must not reach into the space at its end, so {@link #getUnscaledLinedTextWidth()} subtracts it. That can't happen while measuring, because only the
     * layout knows if the fragment ends its line. This has nothing to do with {@link #getTrailingSpace(boolean, boolean)}, which is about paddings.</p>
     */
    float unscaledTrailingSpaceWidth;
    float unscaledTextHeight;
    /** If this is the first fragment of its render line, which has the indents and paddings of the line in front of its text. Set by the layout. */
    boolean startOfRenderLine = false;
    /** If the layout wraps the line behind this fragment. Never TRUE together with {@link #naturalLineBreakAfter}. */
    boolean autoLineBreakAfter;
    /** Only gets changed through {@link #setHovered(boolean)}, because links count their hovered fragments. */
    private boolean hovered = false;
    /** What the fragment was before the layout split it into pieces, and the pieces behind the first one. NULL while the fragment is whole. */
    @Nullable
    private Pieces pieces = null;

    // The cached component and what it got built from, see getRenderComponent()
    @Nullable
    private Component renderComponent = null;
    @Nullable
    private MarkdownFixedWidthText fixedWidthText = null;
    private int renderComponentState;
    private int renderComponentStyleVersion;

    MarkdownTextFragment(@NotNull String text) {
        this.text = text;
    }

    /**
     * Marks the fragments that struck through and underlined text end with. A fragment holds a word and the space behind it, and the line through or below the last word of such text must not reach
     * into that space.
     */
    static void markLinedTextEnds(@NotNull List<MarkdownTextFragment> fragments) {
        MarkdownTextFragment previous = null;
        for (MarkdownTextFragment fragment : fragments) {
            if (fragment.table != null) {
                for (MarkdownTableContext.Row row : fragment.table.rows) {
                    for (MarkdownTableContext.Cell cell : row.cells) markLinedTextEnds(cell.fragments);
                }
            }
            if (previous != null) previous.markLinedTextEnd(fragment);
            previous = fragment;
        }
        if (previous != null) previous.markLinedTextEnd(null);
    }

    private void markLinedTextEnd(@Nullable MarkdownTextFragment next) {
        this.strikethroughEnd = this.strikethrough && ((next == null) || !next.strikethrough);
        this.underlineEnd = this.underlined && ((next == null) || !next.underlined);
    }

    /**
     * Connects a new fragment and everything inside of it with the renderer that shows it, tells the renderer about its image, and measures its text. The parser has to be done with the whole text before that.
     */
    void attach(@NotNull MarkdownRenderer renderer) {
        this.renderer = renderer;
        if (this.table != null) {
            for (MarkdownTableContext.Row row : this.table.rows) {
                for (MarkdownTableContext.Cell cell : row.cells) {
                    for (MarkdownTextFragment fragment : cell.fragments) {
                        fragment.attach(renderer);
                        if (fragment.image != null) this.table.containsImages = true;
                    }
                }
            }
            return;
        }
        if (this.image != null) renderer.images.add(this.image);
        this.unscaledTextHeight = this.separationLine ? 1.0F : renderer.textFont.lineHeight();
        this.updateWidth();
    }

    // ---------------------------------------- Rendering ----------------------------------------

    void render(@NotNull GuiGraphicsExtractor graphics) {

        if (this.table != null) {
            MarkdownTablePainter.render(graphics, this, this.table);
            return;
        }
        if (this.image != null) {
            MarkdownImagePainter.render(graphics, this, this.image);
            return;
        }
        if (this.separationLine) {
            MarkdownSeparatorPainter.render(graphics, this);
            return;
        }

        float scale = this.getScale();
        if (scale <= 0.0F) return;
        if (this.calloutMarker) MarkdownCalloutPainter.renderIcon(graphics, this);
        // The fragments that only end a line and the ones of blank lines have nothing to draw
        if (!this.text.isEmpty() || this.calloutMarker) {
            if (this.strikethrough) MarkdownStrikethroughPainter.render(graphics, this, true);
            this.renderText(graphics, scale);
        }
        if (this.strikethrough) MarkdownStrikethroughPainter.render(graphics, this, false);
        if (this.link != null) MarkdownLinkPainter.renderUnderline(graphics, this);

    }

    private void renderText(@NotNull GuiGraphicsExtractor graphics, float scale) {
        MarkdownTextFont textFont = this.renderer.textFont;
        int color = this.renderer.getRenderColor(this.renderer.style.textColor);
        graphics.pose().pushMatrix();
        try {
            // The font of Minecraft only draws at whole coordinates. Drawing at zero in a pose that got moved to the exact position keeps the text where it belongs, no matter how it is scaled.
            graphics.pose().translate(this.getTextX(), this.getTextY());
            graphics.pose().scale(scale, scale);
            if (this.hasFixedWidthCells()) {
                this.getFixedWidthText().render(graphics, this.renderer, color);
            } else {
                textFont.draw(graphics, this.getRenderComponent(), 0.0F, 0.0F, color, textFont.hasShadow() && (this.code == null));
            }
        } finally {
            graphics.pose().popMatrix();
        }
    }

    /**
     * Returns the component that gets drawn for this fragment.<br>
     * Building it allocates a style chain and a component, so the result stays cached. The cache follows every input that changes without the
     * fragment knowing: the hover state of the link and the end of a line (packed into a state value), and the renderer settings that {@link MarkdownRenderer#fragmentStyleVersion} counts.
     * Everything else the component gets built from belongs to the fragment itself, and changing it has to be followed by {@link #updateWidth()}, which drops the cached component.
     */
    @NotNull
    Component getRenderComponent() {
        int state = MarkdownFragmentText.getState(this);
        if ((this.renderComponent == null) || (this.renderComponentState != state) || (this.renderComponentStyleVersion != this.renderer.fragmentStyleVersion)) {
            this.renderComponent = MarkdownFragmentText.buildComponent(this);
            this.fixedWidthText = null;
            this.renderComponentState = state;
            this.renderComponentStyleVersion = this.renderer.fragmentStyleVersion;
        }
        return this.renderComponent;
    }

    /**
     * Returns if the text of the fragment gets set into cells of the same width, which is what the style can do with the text of code blocks if the font is made for that.
     */
    boolean hasFixedWidthCells() {
        return (this.code != null) && this.code.block && this.renderer.style.codeBlockFixedWidth.get() && (MarkdownFixedWidthText.getCellWidth(this.renderer) > 0.0F);
    }

    /**
     * Returns the text of the fragment set into cells. It gets built from the render component and stays cached as long as that one does.
     */
    @NotNull
    MarkdownFixedWidthText getFixedWidthText() {
        Component component = this.getRenderComponent();
        // The component of text with characters the font of code does not have keeps that font in its parts
        if (this.fixedWidthText == null) this.fixedWidthText = MarkdownFixedWidthText.of(this.renderer, component.getString(), this.renderer.textFont.withCodeFont(component.getStyle()));
        return this.fixedWidthText;
    }

    // ---------------------------------------- Size ----------------------------------------

    /**
     * Measures the text of the fragment again.<br>
     * Has to get called after anything changed that the fragment's text or style gets built from, like its text or formatting.
     */
    void updateWidth() {
        this.renderComponent = null;
        this.fixedWidthText = null;
        this.unscaledTrailingSpaceWidth = 0.0F;
        MarkdownFragmentText.TrailingSpace trailingSpace = MarkdownFragmentText.getTrailingSpace(this);
        String renderText = MarkdownFragmentText.buildText(this, trailingSpace);
        if (this.hasFixedWidthCells()) {
            this.unscaledTextWidth = MarkdownFixedWidthText.getWidth(this.renderer, renderText);
            return;
        }
        MarkdownTextWidthCache widths = this.renderer.textWidthCache;
        Style style = MarkdownFragmentText.buildStyle(this, true);
        boolean separateSpace = (trailingSpace == MarkdownFragmentText.TrailingSpace.SEPARATE);
        this.unscaledTextWidth = widths.getWidth(style, renderText, separateSpace);
        if (separateSpace) {
            this.unscaledTrailingSpaceWidth = this.unscaledTextWidth - widths.getWidth(style, renderText, false);
        } else if ((trailingSpace == MarkdownFragmentText.TrailingSpace.KEEP) && this.hasLinedText() && renderText.endsWith(" ")) {
            this.unscaledTrailingSpaceWidth = this.unscaledTextWidth - widths.getWidth(style, renderText.substring(0, renderText.length() - 1), false);
        }
    }

    /**
     * Returns if the text can have a line below or through it, which the text of links and struck through and underlined text can.
     */
    boolean hasLinedText() {
        return (this.link != null) || this.strikethrough || this.underlined;
    }

    /**
     * Returns the unscaled width of the text without the space at its end, if that space is no part of the lined text of the fragment.
     */
    float getUnscaledLinedTextWidth() {
        return (MarkdownFragmentText.getTrailingSpace(this) != MarkdownFragmentText.TrailingSpace.KEEP) ? (this.unscaledTextWidth - this.unscaledTrailingSpaceWidth) : this.unscaledTextWidth;
    }

    /**
     * Returns the space the fragment keeps free in front of its text. The first fragment of a render line holds the indents and paddings
     * of the line, and the first fragment of inline code holds the padding of its background. All of it scales with the text of the fragment.
     */
    float getLeadingSpace() {
        MarkdownStyle style = this.renderer.style;
        float space = 0.0F;
        if (this.startOfRenderLine) {
            // A quote keeps its indent free on the side of its bar, which is the side it is aligned to, and its padding on the other side
            if ((this.quote != null) && (this.alignment == MarkdownAlignment.LEFT)) space += style.quoteIndent.get();
            if ((this.quote != null) && (this.alignment == MarkdownAlignment.RIGHT)) space += style.quotePaddingSide.get();
            if (this.calloutMarker) space += MarkdownCalloutPainter.getIconSpace(this.renderer);
            if (this.listLevel > 0) space += MarkdownListMarkerPainter.getTextIndent(this);
            if ((this.code != null) && this.code.block) space += style.codeBlockPaddingHorizontal.get();
        }
        if ((this.code != null) && !this.code.block && (this.code.getStart() == this)) space += style.inlineCodePaddingLeft.get();
        return space * this.getScale();
    }

    /**
     * Returns the space the fragment keeps free behind its text, which are the paddings of quotes, code blocks and inline code. The space character at the end of a text is not included, because it's
     * a part of the text.
     *
     * @param endOfRenderLine If the fragment is the last one of its render line. Only then it has the paddings of quotes and code blocks.
     * @param endOfFragment If the piece of the fragment that the caller measures contains the end of the text. Only then it has the padding behind inline code. FALSE is for the layout, which measures
     *                      pieces before it splits the fragment.
     */
    float getTrailingSpace(boolean endOfRenderLine, boolean endOfFragment) {
        MarkdownStyle style = this.renderer.style;
        float space = 0.0F;
        if (endOfRenderLine) {
            if ((this.quote != null) && (this.alignment == MarkdownAlignment.RIGHT)) space += style.quoteIndent.get();
            if ((this.quote != null) && (this.alignment == MarkdownAlignment.LEFT)) space += style.quotePaddingSide.get();
            if ((this.code != null) && this.code.block) space += style.codeBlockPaddingHorizontal.get();
        }
        if (endOfFragment && (this.code != null) && !this.code.block && (this.code.getEnd() == this)) space += style.inlineCodePaddingRight.get();
        return space * this.getScale();
    }

    float getRenderWidth() {
        return this.getRenderWidth(this.naturalLineBreakAfter || this.autoLineBreakAfter);
    }

    /**
     * Returns the width the fragment has as the last or as another fragment of its render line.<br>
     * The layout has to know what a fragment adds to a line when the line ends behind it before it decides that the line does.
     */
    float getRenderWidth(boolean endOfRenderLine) {
        if (this.table != null) return this.table.totalWidth;
        if (this.image != null) return MarkdownImagePainter.getWidth(this.renderer, this.image);
        return this.getLeadingSpace() + this.getTextWidth() + this.getTrailingSpace(endOfRenderLine, true);
    }

    /**
     * Returns the height of what the fragment shows. The paddings above and below it belong to its line.
     */
    float getRenderHeight() {
        if (this.table != null) return MarkdownTablePainter.getHeight(this.renderer, this.table);
        if (this.image != null) return MarkdownImagePainter.getHeight(this.renderer, this.image);
        if (this.separationLine) return MarkdownSeparatorPainter.getHeight(this);
        return this.getTextHeight();
    }

    float getTextX() {
        return this.x + this.getLeadingSpace();
    }

    float getTextY() {
        return this.y + ((this.line != null) ? this.line.paddingTop : 0.0F);
    }

    float getTextWidth() {
        return this.unscaledTextWidth * this.getScale();
    }

    float getTextHeight() {
        return this.unscaledTextHeight * this.getScale();
    }

    float getScale() {
        return this.renderer.scaling.textScale((this.headlineLevel == 0) ? 1.0F : this.renderer.style.headline(this.headlineLevel).scale.get());
    }

    /**
     * Returns if the fragment is in the same render line as the other one. That's how a fragment checks if it sits in the first or last line of its code block.
     */
    boolean isInRenderLineOf(@NotNull MarkdownTextFragment other) {
        return other.line == this.line;
    }

    // ---------------------------------------- Mouse ----------------------------------------

    boolean contains(double x, double y) {
        if ((this.table != null) || ((this.image != null) && this.image.isLoaded())) return isInside(x, y, this.x, this.y, this.getRenderWidth(), this.getRenderHeight());
        return isInside(x, y, this.getTextX(), this.getTextY(), this.getTextWidth(), this.getTextHeight());
    }

    private static boolean isInside(double x, double y, float areaX, float areaY, float width, float height) {
        return (x >= areaX) && (x < (areaX + width)) && (y >= areaY) && (y < (areaY + height));
    }

    /**
     * Returns the link at the given position inside of this fragment, which can be in one of the cells of a table. NULL if there is none.
     */
    @Nullable
    MarkdownLink getLinkAt(double x, double y) {
        if (this.table == null) return this.link;
        for (MarkdownTableContext.Row row : this.table.rows) {
            for (MarkdownTableContext.Cell cell : row.cells) {
                for (MarkdownTextFragment fragment : cell.fragments) {
                    if ((fragment.link != null) && fragment.contains(x, y)) return fragment.link;
                }
            }
        }
        return null;
    }

    /**
     * Sets if the mouse is over the fragment, and keeps the hover state of its link up to date.
     */
    void setHovered(boolean hovered) {
        if (this.hovered == hovered) return;
        this.hovered = hovered;
        if (this.link != null) this.link.hoveredFragments += hovered ? 1 : -1;
    }

    boolean isHovered() {
        return this.hovered;
    }

    // ---------------------------------------- Pieces ----------------------------------------

    /**
     * Returns the last piece of the fragment, which is the fragment itself while it is whole.
     */
    @NotNull
    MarkdownTextFragment getLastPiece() {
        return ((this.pieces == null) || this.pieces.later.isEmpty()) ? this : this.pieces.later.getLast();
    }

    /**
     * Returns the text of the fragment with the text of all of its pieces.
     */
    @NotNull
    String getWholeText() {
        return (this.pieces != null) ? this.pieces.text : this.text;
    }

    /**
     * Returns the unscaled width the part of the whole text between the two indexes has as a piece that does not hold the end of the text.
     *
     * @param style The style for measuring text of this fragment, which {@link MarkdownFragmentText#buildStyle(MarkdownTextFragment, boolean)} builds.
     */
    float measurePiece(@NotNull Style style, int start, int end) {
        return this.renderer.textWidthCache.getWidth(style, this.renderer.applyTextCase(this.getWholeText().substring(start, end)), false);
    }

    /**
     * Adds a piece behind the pieces of this fragment. It is formatted like the fragment and has no text until {@link #setPieceText(MarkdownTextFragment, int, int, float)} gives it one.<br>
     * The fragment has to be split already, which giving it the text of its first piece does.
     */
    @NotNull
    MarkdownTextFragment addPiece() {
        if (this.pieces == null) throw new IllegalStateException("The fragment is not split");
        MarkdownTextFragment piece = new MarkdownTextFragment("");
        // Everything that describes the text of the fragment. What marks the fragment as the first one of something, like of a list item, stays with the first piece.
        piece.renderer = this.renderer;
        piece.unscaledTextHeight = this.unscaledTextHeight;
        piece.sourceLine = this.sourceLine;
        piece.lastSourceLine = this.lastSourceLine;
        piece.textColor = this.textColor;
        piece.bold = this.bold;
        piece.italic = this.italic;
        piece.strikethrough = this.strikethrough;
        piece.underlined = this.underlined;
        piece.minecraftFormatting = this.minecraftFormatting;
        piece.listLevel = this.listLevel;
        piece.listMarker = this.listMarker;
        piece.listNumber = this.listNumber;
        piece.listHasPlusItems = this.listHasPlusItems;
        piece.alignment = this.alignment;
        piece.link = this.link;
        piece.headlineLevel = this.headlineLevel;
        piece.quote = this.quote;
        piece.code = this.code;
        piece.plainText = this.plainText;
        piece.font = this.font;
        this.pieces.later.add(piece);
        return piece;
    }

    /**
     * Gives a piece of this fragment the part of the whole text between the two indexes. The first call splits the fragment.
     *
     * @param piece This fragment, which is its own first piece, or a piece that {@link #addPiece()} added.
     * @param unscaledWidth The width of the part as {@link #measurePiece(Style, int, int)} returns it, or NaN to have the part measured.
     */
    void setPieceText(@NotNull MarkdownTextFragment piece, int start, int end, float unscaledWidth) {
        if (this.pieces == null) this.pieces = new Pieces(this);
        Pieces pieces = this.pieces;
        boolean endOfFragment = (end == pieces.text.length());
        piece.text = pieces.text.substring(start, end);
        piece.renderComponent = null;
        piece.fixedWidthText = null;
        // What the fragment is as the last fragment of something belongs to the piece with the end of its text
        piece.naturalLineBreakAfter = endOfFragment && pieces.naturalLineBreakAfter;
        piece.endOfWord = endOfFragment && pieces.endOfWord;
        piece.strikethroughEnd = endOfFragment && pieces.strikethroughEnd;
        piece.underlineEnd = endOfFragment && pieces.underlineEnd;
        if (endOfFragment || Float.isNaN(unscaledWidth)) {
            // The end of the text can be a space that gets measured in a way of its own
            piece.updateWidth();
        } else {
            piece.unscaledTextWidth = unscaledWidth;
            piece.unscaledTrailingSpaceWidth = 0.0F;
        }
    }

    /**
     * Makes the fragment whole again, the way it was before the layout split it. The pieces behind the first one are no part of the text after that.
     */
    void joinPieces() {
        Pieces pieces = this.pieces;
        if (pieces == null) return;
        this.resetHoveredPieces();
        this.pieces = null;
        this.text = pieces.text;
        this.unscaledTextWidth = pieces.unscaledTextWidth;
        this.unscaledTrailingSpaceWidth = pieces.unscaledTrailingSpaceWidth;
        this.naturalLineBreakAfter = pieces.naturalLineBreakAfter;
        this.endOfWord = pieces.endOfWord;
        this.strikethroughEnd = pieces.strikethroughEnd;
        this.underlineEnd = pieces.underlineEnd;
        this.renderComponent = null;
        this.fixedWidthText = null;
    }

    /**
     * Makes the pieces behind the first one forget that the mouse was over them. Links count their hovered fragments, so a piece has to do this before it goes away.
     */
    void resetHoveredPieces() {
        if (this.pieces == null) return;
        for (MarkdownTextFragment piece : this.pieces.later) piece.setHovered(false);
    }

    /**
     * A line can end inside of a fragment whose text is of a script without spaces between words. The layout splits such a fragment into
     * one piece for every line it is in: the fragment itself becomes the first piece and keeps the start of its text, and every other
     * piece is a new fragment that is formatted like it.
     *
     * <p>The pieces behind the first one only are in the render lines, and only until the next layout, which starts with the whole fragment again.
     * They are in none of the lists the parser fills, like the fragments of a link or of a quote. The first fragment of such a list still is
     * the right one that way, and whoever needs the last one has to ask it for its {@link MarkdownTextFragment#getLastPiece() last piece}.</p>
     */
    private static final class Pieces {

        /** What the fragment was before it got split. */
        private final String text;
        private final float unscaledTextWidth;
        private final float unscaledTrailingSpaceWidth;
        private final boolean naturalLineBreakAfter;
        private final boolean endOfWord;
        private final boolean strikethroughEnd;
        private final boolean underlineEnd;
        /** The pieces behind the fragment, which is its own first piece, in the order of the text. */
        private final List<MarkdownTextFragment> later = new ArrayList<>();

        private Pieces(@NotNull MarkdownTextFragment fragment) {
            this.text = fragment.text;
            this.unscaledTextWidth = fragment.unscaledTextWidth;
            this.unscaledTrailingSpaceWidth = fragment.unscaledTrailingSpaceWidth;
            this.naturalLineBreakAfter = fragment.naturalLineBreakAfter;
            this.endOfWord = fragment.endOfWord;
            this.strikethroughEnd = fragment.strikethroughEnd;
            this.underlineEnd = fragment.underlineEnd;
        }

    }

}
