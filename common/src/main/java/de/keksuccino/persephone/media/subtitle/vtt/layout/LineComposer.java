package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.font.SelectedFont;
import de.keksuccino.persephone.media.subtitle.shape.BidiText;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Puts the characters of a line at their places, in the order in which they are on the screen. The result is a part of a {@link CueBox}: fragments of text, and the areas behind all elements.
 */
final class LineComposer {

    /** An element has a lower number than everything inside of it. */
    private static final Comparator<ElementBox> TREE_ORDER = Comparator.comparingInt(box -> box.element().getIndex());

    private final CueBox box;
    private final CueStyle[] styles;
    private final ElementFont[] fonts;
    private final LineMetrics metrics;
    private LineBox line;

    /** The area of every element that can still grow, see {@link #addArea}. A left edge of NaN means that there is none. */
    private final double[] areaLefts;
    private final double[] areaRights;
    private final int[] areaBaselines;
    private final List<CueNode> openAreas = new ArrayList<>();
    private final List<ElementBox> finishedAreas = new ArrayList<>();

    /** If the next fragment has Chinese, Japanese, Korean or similar characters. */
    private boolean ideographic;
    /** The glyphs that become the next fragment. */
    private int glyphCount;
    private int[] glyphs = new int[32];
    private double[] glyphX = new double[32];
    private double[] glyphY = new double[32];

    LineComposer(@NotNull CueBox box, @NotNull CueStyle @NotNull [] styles, @NotNull ElementFont @NotNull [] fonts) {
        this.box = box;
        this.styles = styles;
        this.fonts = fonts;
        this.metrics = new LineMetrics(styles, fonts, box.isVertical());
        this.areaLefts = new double[fonts.length];
        this.areaRights = new double[fonts.length];
        this.areaBaselines = new int[fonts.length];
        Arrays.fill(this.areaLefts, Double.NaN);
    }

    /**
     * Adds a line to the cue.
     *
     * @param end Behind the last character that needs space.
     * @param left Where the line starts, in pixels.
     * @param top How high all lines before it are together.
     * @return The height of the line.
     */
    int compose(@NotNull ShapedText text, int start, int end, @NotNull CueNode root, double left, int top, boolean rightToLeft) {
        this.metrics.measure(text, start, end, root);
        this.line = new LineBox(this.box.getLines().size(), top, Math.max(0, this.metrics.getAscent() + this.metrics.getDescent()), this.metrics.getAscent());
        this.box.addLine(this.line);
        this.addText(text, start, end, left, this.line.baseline(), null, rightToLeft, 0.0);
        for (CueNode element : this.openAreas) this.finishArea(element);
        this.openAreas.clear();
        this.finishedAreas.sort(TREE_ORDER);
        this.finishedAreas.forEach(this.box::addElementBox);
        this.finishedAreas.clear();
        return this.line.height();
    }

    /**
     * Adds a part of a text.
     *
     * @param x Where it starts in the line.
     * @param container The areas behind this element and the ones around it are somebody else's job. NULL for none.
     * @param gap Additional space between characters, see {@link #canStretchAfter}.
     */
    private void addText(@NotNull ShapedText text, int start, int end, double x, int baseline, @Nullable CueNode container, boolean rightToLeft, double gap) {
        int[] order = text.rightToLeft ? findOrder(text, start, end, rightToLeft) : null;
        CueNode node = null;
        SelectedFont font = null;
        boolean upright = false;
        double fragmentLeft = x;
        for (int i = start; i < end; i++) {
            int index = (order != null) ? order[i - start] : i;
            double width = text.positions[index + 1] - text.positions[index];
            InlineObject object = text.getObject(index);
            boolean ideographic = text.startsCluster[index] ? CharacterData.isUpright(text.content.characters[index]) : this.ideographic;
            boolean continues = (object == null) && (text.content.nodes[index] == node) && (text.fonts[index] == font) && (text.upright[index] == upright) && (ideographic == this.ideographic);
            if (!continues) {
                this.finishFragment(node, font, fragmentLeft, x, baseline, upright);
                this.ideographic = ideographic;
                node = (object == null) ? text.content.nodes[index] : null;
                font = text.fonts[index];
                upright = text.upright[index];
                fragmentLeft = x;
            }
            if (object != null) {
                this.addObject(object, text.content.getElement(index), x, x + width, baseline);
            } else if (font != null) {
                this.addGlyphs(text, index, x, this.fonts[text.content.getElement(index).getIndex()].size());
            }
            double right = x + width;
            if ((gap > 0.0) && (i < (end - 1)) && canStretchAfter(text, index)) right += gap;
            if (right > x) this.addAreas(text.content.getElement(index), container, x, right, baseline);
            x = right;
        }
        this.finishFragment(node, font, fragmentLeft, x, baseline, upright);
    }

    /**
     * The characters of the line from left to right.
     */
    private static int @NotNull [] findOrder(@NotNull ShapedText text, int start, int end, boolean rightToLeft) {
        // Ordering changes the levels at the end of the line, and only works on the original positions
        byte[] levels = Arrays.copyOf(text.levels, end);
        int[] order = new int[end];
        BidiText.reorder(text.content.characters, start, end, rightToLeft ? 1 : 0, levels, order);
        return Arrays.copyOfRange(order, start, end);
    }

    private void addGlyphs(@NotNull ShapedText text, int index, double x, double size) {
        OpenTypeFont font = text.fonts[index].font();
        double unit = size / font.getUnitsPerEm();
        for (int i = text.glyphStarts[index], end = i + text.glyphCounts[index]; i < end; i++) {
            int glyph = text.glyphs[i];
            if (text.upright[index]) {
                // The square of the character ends at the lower edge of the em square, and its glyph is in the middle of the line
                this.addGlyph(glyph, x + text.advances[i] + (font.getTypoDescender() * unit) + text.offsetsY[i], text.offsetsX[i] - ((font.getAdvance(glyph) * unit) / 2.0));
            } else {
                this.addGlyph(glyph, x + text.offsetsX[i], text.offsetsY[i]);
            }
            x += text.advances[i];
        }
    }

    private void addGlyph(int glyph, double x, double y) {
        if (this.glyphCount == this.glyphs.length) {
            int capacity = this.glyphCount * 2;
            this.glyphs = Arrays.copyOf(this.glyphs, capacity);
            this.glyphX = Arrays.copyOf(this.glyphX, capacity);
            this.glyphY = Arrays.copyOf(this.glyphY, capacity);
        }
        this.glyphs[this.glyphCount] = glyph;
        this.glyphX[this.glyphCount] = x;
        this.glyphY[this.glyphCount] = y;
        this.glyphCount++;
    }

    /**
     * Turns the collected glyphs into a fragment. Does nothing if there are none.
     *
     * @param baseline The one that all fonts of the line share.
     */
    private void finishFragment(@Nullable CueNode node, @Nullable SelectedFont font, double left, double right, int baseline, boolean upright) {
        if ((this.glyphCount == 0) || (node == null) || (font == null)) return;
        double size = this.fonts[node.getParent().getIndex()].size();
        // The middle of the font is in the middle of a vertical line
        if (this.box.isVertical() && !upright) baseline += Math.floorDiv(ElementFont.getAscent(font.font(), size) - ElementFont.getDescent(font.font(), size), 2);
        this.addFragment(node, font, size, left, right, baseline, upright, 1.0);
    }

    private void addFragment(@NotNull CueNode node, @NotNull SelectedFont font, double size, double left, double right, int baseline, boolean upright, double scaleX) {
        this.box.addFragment(new TextFragment(this.line, node, font, size, left, right, baseline, upright, this.ideographic, scaleX, Arrays.copyOf(this.glyphs, this.glyphCount), Arrays.copyOf(this.glyphX, this.glyphCount), Arrays.copyOf(this.glyphY, this.glyphCount)));
        this.glyphCount = 0;
    }

    private void addObject(@NotNull InlineObject object, @NotNull CueNode element, double left, double right, int baseline) {
        if (!object.isRuby()) {
            this.addCombined(object.shapedText, left, right, baseline);
            return;
        }
        this.addSpread(object.shapedText, left, right, object.getTextWidth(), baseline, element);
        boolean over = this.styles[object.annotationElement.getIndex()].rubyOver;
        int annotationBaseline = over ? (baseline - this.metrics.getAscent(element) - object.annotationDescent) : (baseline + this.metrics.getDescent(element) + object.annotationAscent);
        this.addSpread(object.shapedAnnotation, left, right, object.getAnnotationWidth(), annotationBaseline, object.annotationElement);
        // The area behind the small text is as wide as the ruby, also if the text isn't
        this.addArea(object.annotationElement, left, right, annotationBaseline);
    }

    /**
     * Adds one of the texts of a ruby. The shorter one gets spaces between its characters if they are Japanese or similar, otherwise it's in the middle ({@code ruby-align: space-around}).
     */
    private void addSpread(@NotNull ShapedText text, double left, double right, double width, int baseline, @NotNull CueNode container) {
        int parts = 1;
        for (int i = 0; i < (text.length - 1); i++) {
            if (canStretchAfter(text, i)) parts++;
        }
        double gap = Math.max(0.0, (right - left - width) / parts);
        this.addText(text, 0, text.length, left + (gap / 2.0), baseline, container, text.rightToLeftParagraphs.get(0), gap);
    }

    private static boolean canStretchAfter(@NotNull ShapedText text, int index) {
        return ((index + 1) < text.length) && text.startsCluster[index + 1] && (CharacterData.isUpright(text.content.characters[index]) || CharacterData.isUpright(text.content.characters[index + 1]));
    }

    /**
     * Adds characters that stand next to each other in vertical text, all together in the square of a single one.
     */
    private void addCombined(@NotNull ShapedText text, double top, double bottom, int middle) {
        double size = bottom - top;
        double width = text.getWidth(0, text.length);
        double scale = (width > size) ? (size / width) : 1.0;
        int start = 0;
        for (int end = 1; end <= text.length; end++) {
            if ((end < text.length) && (text.fonts[end] == text.fonts[start])) continue;
            SelectedFont font = text.fonts[start];
            if (font != null) {
                double baseline = top + ((size + ElementFont.getAscent(font.font(), size) - ElementFont.getDescent(font.font(), size)) / 2.0);
                for (int i = start; i < end; i++) {
                    double x = text.positions[i] - (width / 2.0);
                    for (int glyph = text.glyphStarts[i], last = glyph + text.glyphCounts[i]; glyph < last; glyph++) {
                        this.addGlyph(text.glyphs[glyph], baseline + text.offsetsY[glyph], (x + text.offsetsX[glyph]) * scale);
                        x += text.advances[glyph];
                    }
                }
                if (this.glyphCount > 0) this.addFragment(text.content.nodes[start], font, size, top, bottom, middle, true, scale);
            }
            start = end;
        }
    }

    /**
     * Adds an area behind an element and all elements around it.
     *
     * @param container Doesn't get an area itself. NULL if all of them get one.
     */
    private void addAreas(@NotNull CueNode element, @Nullable CueNode container, double left, double right, int baseline) {
        for (CueNode node = element; (node != null) && (node != container); node = node.getParent()) this.addArea(node, left, right, baseline);
    }

    /**
     * Adds an area behind an element. If the last one ends exactly where it starts, both become one.
     */
    private void addArea(@NotNull CueNode element, double left, double right, int baseline) {
        int index = element.getIndex();
        if (Double.isNaN(this.areaLefts[index])) {
            this.openAreas.add(element);
        } else if ((this.areaRights[index] == left) && (this.areaBaselines[index] == baseline)) {
            this.areaRights[index] = right;
            return;
        } else {
            this.finishArea(element);
        }
        this.areaLefts[index] = left;
        this.areaRights[index] = right;
        this.areaBaselines[index] = baseline;
    }

    private void finishArea(@NotNull CueNode element) {
        int index = element.getIndex();
        int baseline = this.areaBaselines[index];
        this.finishedAreas.add(new ElementBox(this.line, element, this.areaLefts[index], this.areaRights[index], baseline - this.metrics.getAscent(element), baseline + this.metrics.getDescent(element), baseline - this.metrics.getFontAscent(element)));
        this.areaLefts[index] = Double.NaN;
    }

}
