package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.font.SelectedFont;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;

/**
 * Finds out how much space a line needs above and below its baseline (CSS 2.2, section 10.8), and how high the areas behind its elements are.<br><br>
 *
 * Every element needs the height of its own font, also if its characters come from other ones. In vertical text, the fonts aren't aligned by their baselines, but by their middle. So everything above and below it is the same there.
 */
final class LineMetrics {

    private final CueStyle[] styles;
    private final ElementFont[] fonts;
    private final boolean vertical;
    /** The area of every element above and below the baseline, only right for the elements in {@link #lineNumbers} with the current number. */
    private final int[] ascents;
    private final int[] descents;
    private final int[] lineNumbers;
    private int lineNumber;
    private int ascent;
    private int descent;

    LineMetrics(@NotNull CueStyle @NotNull [] styles, @NotNull ElementFont @NotNull [] fonts, boolean vertical) {
        this.styles = styles;
        this.fonts = fonts;
        this.vertical = vertical;
        this.ascents = new int[fonts.length];
        this.descents = new int[fonts.length];
        this.lineNumbers = new int[fonts.length];
    }

    /**
     * Measures a part of a text as a line of its own.
     *
     * @param element An element that needs its space in any case, because the line is directly in it.
     */
    void measure(@NotNull ShapedText text, int start, int end, @NotNull CueNode element) {
        this.lineNumber++;
        this.ascent = Integer.MIN_VALUE;
        this.descent = Integer.MIN_VALUE;
        this.addElement(element);
        this.addText(text, start, end);
    }

    /**
     * The space above the baseline, in whole pixels.
     */
    int getAscent() {
        return this.ascent;
    }

    int getDescent() {
        return this.descent;
    }

    /**
     * How far the area behind an element of the line reaches above the baseline.
     */
    int getAscent(@NotNull CueNode element) {
        return this.ascents[element.getIndex()];
    }

    int getDescent(@NotNull CueNode element) {
        return this.descents[element.getIndex()];
    }

    /**
     * Like {@link #getAscent(CueNode)}, but only for the font of the element itself.
     */
    int getFontAscent(@NotNull CueNode element) {
        ElementFont font = this.fonts[element.getIndex()];
        return this.vertical ? ((font.getAscent() + font.getDescent() + 1) / 2) : font.getAscent();
    }

    private void addText(@NotNull ShapedText text, int start, int end) {
        CueNode lastElement = null;
        SelectedFont lastFont = null;
        for (int i = start; i < end; i++) {
            CueNode element = text.content.getElement(i);
            SelectedFont font = text.fonts[i];
            InlineObject object = text.getObject(i);
            if ((object == null) && (element == lastElement) && (font == lastFont)) continue;
            lastElement = element;
            lastFont = font;
            this.addElement(element);
            if (object != null) {
                this.addObject(object, element);
            } else if (font != null) {
                this.addFont(font.font(), element);
            }
        }
    }

    /**
     * Adds an element and everything around it that isn't there yet.
     */
    private void addElement(@NotNull CueNode element) {
        for (CueNode node = element; (node != null) && (this.lineNumbers[node.getIndex()] != this.lineNumber); node = node.getParent()) {
            int index = node.getIndex();
            this.lineNumbers[index] = this.lineNumber;
            this.setArea(index, this.fonts[index].getAscent(), this.fonts[index].getDescent());
            this.addHeight(this.styles[index], this.fonts[index].fonts().getMain().font(), this.fonts[index].size(), this.ascents[index], this.descents[index]);
        }
    }

    private void setArea(int element, int ascent, int descent) {
        this.ascents[element] = this.vertical ? ((ascent + descent + 1) / 2) : ascent;
        this.descents[element] = this.vertical ? ((ascent + descent) / 2) : descent;
    }

    /**
     * Distributes additional space for the line to both sides.
     */
    private void addHeight(@NotNull CueStyle style, @NotNull OpenTypeFont font, double size, int ascent, int descent) {
        int space = (int) Math.rint(style.getLineHeight(ascent + descent + ElementFont.getLineGap(font, size))) - ascent - descent;
        int above = Math.floorDiv(space, 2);
        this.ascent = Math.max(this.ascent, ascent + above);
        this.descent = Math.max(this.descent, descent + space - above);
    }

    /**
     * Fonts that replace the one of the element are often higher. The area behind the text grows with them, also for the elements around it that have the same size. Otherwise there would be gaps between the lines.
     */
    private void addFont(@NotNull OpenTypeFont font, @NotNull CueNode element) {
        ElementFont elementFont = this.fonts[element.getIndex()];
        double size = elementFont.size();
        if (font == elementFont.fonts().getMain().font()) return;
        int ascent = ElementFont.getAscent(font, size);
        int descent = ElementFont.getDescent(font, size);
        if (this.vertical) {
            int height = ascent + descent;
            ascent = (height + 1) / 2;
            descent = height / 2;
        }
        if (Double.isNaN(this.styles[element.getIndex()].lineHeight)) this.addHeight(this.styles[element.getIndex()], font, size, ascent, descent);
        for (CueNode node = element; (node != null) && (this.fonts[node.getIndex()].size() == size) && (this.lineNumbers[node.getIndex()] == this.lineNumber); node = node.getParent()) {
            this.ascents[node.getIndex()] = Math.max(this.ascents[node.getIndex()], ascent);
            this.descents[node.getIndex()] = Math.max(this.descents[node.getIndex()], descent);
        }
    }

    /**
     * The small text of a ruby is directly above or below the area of its normal text.
     */
    private void addObject(@NotNull InlineObject object, @NotNull CueNode element) {
        if (!object.isRuby()) return;
        this.addText(object.shapedText, 0, object.shapedText.length);
        int ascent = this.ascent;
        int descent = this.descent;
        this.ascent = Integer.MIN_VALUE;
        this.descent = Integer.MIN_VALUE;
        // The elements around it are there already, so only the ones of the small text count
        this.addElement(object.annotationElement);
        this.addText(object.shapedAnnotation, 0, object.shapedAnnotation.length);
        object.annotationAscent = this.ascent;
        object.annotationDescent = this.descent;
        int height = this.ascent + this.descent;
        boolean over = this.styles[object.annotationElement.getIndex()].rubyOver;
        this.ascent = over ? Math.max(ascent, this.getAscent(element) + height) : ascent;
        this.descent = over ? descent : Math.max(descent, this.getDescent(element) + height);
    }

}
