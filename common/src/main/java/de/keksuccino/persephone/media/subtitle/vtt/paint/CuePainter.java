package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.glyph.GlyphMasks;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentComposer;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeCache;
import de.keksuccino.persephone.media.subtitle.glyph.ShapePainter;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.TextShadow;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import de.keksuccino.persephone.media.subtitle.vtt.layout.CueBox;
import de.keksuccino.persephone.media.subtitle.vtt.layout.ElementBox;
import de.keksuccino.persephone.media.subtitle.vtt.layout.LineBox;
import de.keksuccino.persephone.media.subtitle.vtt.layout.TextFragment;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds out what has to get drawn for a cue, in the right order (CSS 2.2, appendix E). It goes line by line, and every line has these layers: the areas behind the elements, then the shadows, the lines below the text, the text itself, and the lines
 * through it. An element that is partly transparent is a layer of its own with everything in it, and comes after all normal ones.
 */
public final class CuePainter {

    private final FrameBudget budget;
    private final MaskPainter masks;
    private final DecorationPainter decorations;
    private int width;
    private int height;

    public CuePainter(@NotNull ShapeCache shapes, @NotNull GlyphMasks glyphMasks, @NotNull SegmentComposer composer, @NotNull FrameBudget budget) {
        this.budget = budget;
        this.masks = new MaskPainter(shapes, new ShapePainter(shapes, glyphMasks, composer));
        this.decorations = new DecorationPainter(this.masks);
    }

    /**
     * @param width The size of the canvas in pixels.
     */
    public void setCanvas(int width, int height) {
        this.width = width;
        this.height = height;
        this.budget.setCanvas(width, height);
    }

    /**
     * @param styles By {@link CueNode#getIndex()}.
     * @param x Position of the cue on the canvas in pixels.
     * @param movement How far {@link CuePicture#draw} can move the picture. Everything that is farther outside of the canvas gets left out.
     */
    @NotNull
    public CuePicture paint(@NotNull CueBox box, @NotNull CueStyle @NotNull [] styles, int x, int y, int movement) {
        CuePicture picture = new CuePicture(this.budget);
        CuePlace place = new CuePlace(box, x, y);
        this.masks.begin(place, picture, this.width, this.height, movement);
        this.decorations.begin(place, picture);
        Layer root = createLayers(box, styles);
        if (root != null) this.paint(root, place, styles, picture);
        return picture;
    }

    /**
     * Draws the area of a region, without its cues.
     */
    @NotNull
    public CuePicture paintArea(@NotNull CueStyle style, int left, int top, int right, int bottom) {
        CuePicture picture = new CuePicture(this.budget);
        int[] area = {left, top, right, bottom};
        if (style.visible) BackgroundPainter.paint(area, area, style, this.width, this.height, 0, picture);
        return picture;
    }

    /**
     * Draws the outline of a region.
     */
    @NotNull
    public CuePicture paintOutline(@NotNull CueStyle style, int left, int top, int right, int bottom) {
        CuePicture picture = new CuePicture(this.budget);
        if (OutlinePainter.hasOutline(style)) OutlinePainter.paint(List.of(new int[] {left, top, right, bottom}), style, this.width, this.height, 0, picture);
        return picture;
    }

    /**
     * Sorts everything in the cue by the layers that it belongs to. The order of the lines stays the same.
     *
     * @return NULL if there is nothing.
     */
    @Nullable
    private static Layer createLayers(@NotNull CueBox box, @NotNull CueStyle @NotNull [] styles) {
        if (box.getElementBoxes().isEmpty()) return null;
        Layer[] layers = new Layer[styles.length];
        CueNode node = box.getElementBoxes().get(0).element();
        while (node.getParent() != null) node = node.getParent();
        Layer root = new Layer(node);
        layers[node.getIndex()] = root;
        for (ElementBox elementBox : box.getElementBoxes()) findLayer(elementBox.element(), layers, styles).boxes.add(elementBox);
        for (TextFragment fragment : box.getFragments()) findLayer(fragment.node().getParent(), layers, styles).fragments.add(fragment);
        return root;
    }

    @NotNull
    private static Layer findLayer(@NotNull CueNode element, @Nullable Layer @NotNull [] layers, @NotNull CueStyle @NotNull [] styles) {
        Layer layer = layers[element.getIndex()];
        if (layer != null) return layer;
        layer = findLayer(element.getParent(), layers, styles);
        if (styles[element.getIndex()].opacity < 1.0) {
            Layer inner = new Layer(element);
            layer.layers.add(inner);
            layer = inner;
        }
        layers[element.getIndex()] = layer;
        return layer;
    }

    private void paint(@NotNull Layer layer, @NotNull CuePlace place, @NotNull CueStyle @NotNull [] styles, @NotNull CuePicture picture) {
        int opacity = (int) Math.round(styles[layer.element.getIndex()].opacity * 255.0);
        if (opacity <= 0) return;
        if (opacity < 255) picture.beginGroup();
        int box = 0;
        int fragment = 0;
        while ((box < layer.boxes.size()) && !picture.isTooLarge()) {
            LineBox line = layer.boxes.get(box).line();
            int boxEnd = box;
            while ((boxEnd < layer.boxes.size()) && (layer.boxes.get(boxEnd).line() == line)) boxEnd++;
            // A line can also have text without a width, and then there is no area behind it
            while ((fragment < layer.fragments.size()) && (layer.fragments.get(fragment).line().number() < line.number())) fragment++;
            int fragmentEnd = fragment;
            while ((fragmentEnd < layer.fragments.size()) && (layer.fragments.get(fragmentEnd).line() == line)) fragmentEnd++;
            if (this.isVisible(place, line)) this.paintLine(layer, layer.boxes.subList(box, boxEnd), layer.fragments.subList(fragment, fragmentEnd), place, styles, picture);
            box = boxEnd;
            fragment = fragmentEnd;
        }
        for (Layer inner : layer.layers) this.paint(inner, place, styles, picture);
        this.paintOutlines(layer, place, styles, picture);
        if (opacity < 255) picture.endGroup(opacity);
    }

    /**
     * If anything of a line can be on the canvas. Shadows can reach far, and letters can be larger than their line, so lines close to the canvas count too.
     */
    private boolean isVisible(@NotNull CuePlace place, @NotNull LineBox line) {
        int[] area = place.getRectangle(line, 0.0, 0.0, 0, line.height());
        int start = place.box().isVertical() ? area[0] : area[1];
        int end = place.box().isVertical() ? area[2] : area[3];
        int size = place.box().isVertical() ? this.width : this.height;
        int reach = this.masks.getArea().padding() + (2 * size);
        return (end > -reach) && (start < (size + reach));
    }

    private void paintLine(@NotNull Layer layer, @NotNull List<ElementBox> boxes, @NotNull List<TextFragment> fragments, @NotNull CuePlace place, @NotNull CueStyle @NotNull [] styles, @NotNull CuePicture picture) {
        boolean hasLines = false;
        for (ElementBox box : boxes) {
            CueStyle style = styles[box.element().getIndex()];
            hasLines |= style.decorationLines != 0;
            // The area behind the complete text doesn't belong to the text itself, so it's there even if the text is hidden
            if (!style.visible && (box.element().getParent() != null)) continue;
            int[] area = place.getRectangle(box.line(), box.left(), box.right(), box.top(), box.bottom());
            boolean joinsLines = (style.backgroundGradient != null) && (area[0] < area[2]) && (area[1] < area[3]);
            BackgroundPainter.paint(area, joinsLines ? layer.joinLines(box, area, place.box().isVertical()) : area, style, this.width, this.height, this.masks.getArea().padding(), picture);
        }
        for (TextFragment fragment : fragments) this.paintShadows(fragment, getStyle(fragment, styles), picture);
        for (TextFragment fragment : fragments) {
            CueStyle style = getStyle(fragment, styles);
            if (style.letterBorder <= 0.0) continue;
            PlacedMasks masks = this.paintText(fragment, style);
            if (masks != null) picture.addMask(masks, masks.masks().border, style.letterBorderColor);
        }
        if (hasLines) this.paintDecorations(boxes, fragments, styles, CueStyle.UNDERLINE);
        if (hasLines) this.paintDecorations(boxes, fragments, styles, CueStyle.OVERLINE);
        for (TextFragment fragment : fragments) {
            CueStyle style = getStyle(fragment, styles);
            PlacedMasks masks = this.paintText(fragment, style);
            if (masks != null) picture.addMask(masks, masks.masks().text, style.color);
        }
        if (hasLines) this.paintDecorations(boxes, fragments, styles, CueStyle.LINE_THROUGH);
    }

    @NotNull
    private static CueStyle getStyle(@NotNull TextFragment fragment, @NotNull CueStyle @NotNull [] styles) {
        return styles[fragment.node().getParent().getIndex()];
    }

    /**
     * @return NULL if the text is invisible.
     */
    @Nullable
    private PlacedMasks paintText(@NotNull TextFragment fragment, @NotNull CueStyle style) {
        boolean visible = style.visible && (((style.color >>> 24) != 0) || (style.letterBorder > 0.0));
        return visible ? this.masks.paintText(fragment, style.letterBorder, (style.color >>> 24) == 0xFF) : null;
    }

    private void paintShadows(@NotNull TextFragment fragment, @NotNull CueStyle style, @NotNull CuePicture picture) {
        if (!style.visible) return;
        // The first shadow is on top
        for (int i = style.shadows.size() - 1; i >= 0; i--) {
            TextShadow shadow = style.shadows.get(i);
            int color = shadow.color().resolve(style.color);
            if ((color >>> 24) == 0) continue;
            PlacedMasks masks = this.masks.paintShadow(fragment, style.letterBorder, shadow);
            if (masks != null) picture.addMask(masks, masks.masks().shadow, color);
        }
    }

    private void paintDecorations(@NotNull List<ElementBox> boxes, @NotNull List<TextFragment> fragments, @NotNull CueStyle @NotNull [] styles, int kind) {
        for (ElementBox box : boxes) {
            CueStyle style = styles[box.element().getIndex()];
            if (((style.decorationLines & kind) != 0) && style.visible) this.decorations.paint(box, style, kind, fragments);
        }
    }

    private void paintOutlines(@NotNull Layer layer, @NotNull CuePlace place, @NotNull CueStyle @NotNull [] styles, @NotNull CuePicture picture) {
        List<CueNode> elements = new ArrayList<>(0);
        for (ElementBox box : layer.boxes) {
            if (OutlinePainter.hasOutline(styles[box.element().getIndex()]) && !elements.contains(box.element())) elements.add(box.element());
        }
        for (CueNode element : elements) {
            List<int[]> areas = new ArrayList<>();
            for (ElementBox box : layer.boxes) {
                if (box.element() == element) areas.add(place.getRectangle(box.line(), box.left(), box.right(), box.top(), box.bottom()));
            }
            OutlinePainter.paint(areas, styles[element.getIndex()], this.width, this.height, this.masks.getArea().padding(), picture);
        }
    }

    /**
     * The things that share an opacity.
     */
    private static final class Layer {

        /** The element that the opacity belongs to. */
        private final CueNode element;
        private final List<ElementBox> boxes = new ArrayList<>();
        private final List<TextFragment> fragments = new ArrayList<>();
        private final List<Layer> layers = new ArrayList<>(0);

        private Layer(@NotNull CueNode element) {
            this.element = element;
        }

        /**
         * Finds the area that an element would have if all of its lines were one long line.
         *
         * @param area The one of the box, left, top, right and bottom.
         */
        private int @NotNull [] joinLines(@NotNull ElementBox box, int @NotNull [] area, boolean vertical) {
            double before = 0.0;
            double length = 0.0;
            for (ElementBox other : this.boxes) {
                if (other == box) before = length;
                if (other.element() == box.element()) length += other.right() - other.left();
            }
            int side = vertical ? 1 : 0;
            int[] complete = area.clone();
            complete[side] = area[side] - (int) Math.round(before);
            complete[side + 2] = complete[side] + (int) Math.round(length);
            return complete;
        }

    }

}
