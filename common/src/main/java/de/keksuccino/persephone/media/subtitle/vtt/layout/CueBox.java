package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueSettings.WritingDirection;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * The finished layout of a cue, without its place in the video.
 */
public final class CueBox {

    private final WritingDirection direction;
    private final int length;
    private final ElementFont[] fonts;
    private final List<LineBox> lines = new ArrayList<>(2);
    private int depth;
    private final List<ElementBox> elementBoxes = new ArrayList<>();
    private final List<TextFragment> fragments = new ArrayList<>();

    /**
     * @param length How long the lines can be, in pixels.
     * @param fonts By {@link CueNode#getIndex()}.
     */
    CueBox(@NotNull WritingDirection direction, int length, @NotNull ElementFont @NotNull [] fonts) {
        this.direction = direction;
        this.length = length;
        this.fonts = fonts;
    }

    void addLine(@NotNull LineBox line) {
        this.lines.add(line);
        this.depth += line.height();
    }

    void addElementBox(@NotNull ElementBox box) {
        this.elementBoxes.add(box);
    }

    void addFragment(@NotNull TextFragment fragment) {
        this.fragments.add(fragment);
    }

    /**
     * If there is nothing at all, not even an empty line.
     */
    public boolean isEmpty() {
        return this.lines.isEmpty();
    }

    public boolean isVertical() {
        return this.direction.isVertical();
    }

    @NotNull
    public WritingDirection getDirection() {
        return this.direction;
    }

    /**
     * Width on the screen in pixels, for vertical text too.
     */
    public int getWidth() {
        return this.isVertical() ? this.depth : this.length;
    }

    public int getHeight() {
        return this.isVertical() ? this.length : this.depth;
    }

    /**
     * How high the first line is, or how wide in vertical text.
     */
    int getFirstLineHeight() {
        return this.lines.get(0).height();
    }

    @NotNull
    public ElementFont getFont(@NotNull CueNode element) {
        return this.fonts[element.getIndex()];
    }

    @NotNull
    public List<LineBox> getLines() {
        return this.lines;
    }

    /**
     * The areas behind the text of all elements, line by line. In every line, an element comes before the ones inside of it.
     */
    @NotNull
    public List<ElementBox> getElementBoxes() {
        return this.elementBoxes;
    }

    /**
     * The text of all lines, line by line.
     */
    @NotNull
    public List<TextFragment> getFragments() {
        return this.fragments;
    }

    /**
     * Where the left edge of a vertical line is on the screen, relative to the left edge of the cue. For horizontal text, it's the top edge of the line, relative to the top edge of the cue.
     */
    public int getLineOffset(@NotNull LineBox line) {
        return (this.direction == WritingDirection.VERTICAL_GROWING_LEFT) ? (this.depth - line.top() - line.height()) : line.top();
    }

}
