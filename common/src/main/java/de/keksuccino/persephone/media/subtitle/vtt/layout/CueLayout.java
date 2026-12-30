package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.Viewport;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueSettings;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueSettings.Alignment;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttCue;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Makes the layout of single cues: how wide they are, which lines they have, and where everything in them is (sections 7.2 and 7.3 of the WebVTT specification). Where a cue is in the video isn't decided here.
 */
public final class CueLayout {

    private final SubtitleFonts fonts;
    private final ContentShaper shaper = new ContentShaper();
    private final LineSplitter splitter = new LineSplitter();

    public CueLayout(@NotNull SubtitleFonts fonts) {
        this.fonts = fonts;
    }

    /**
     * @param styles By {@link CueNode#getIndex()}.
     * @param area The area that the cue belongs to: the video, or its region.
     */
    @NotNull
    public PlacedCue layout(@NotNull VttCue cue, @NotNull CueStyle @NotNull [] styles, @NotNull Viewport area) {
        CueSettings settings = cue.getSettings();
        boolean vertical = settings.direction().isVertical();
        CueNode root = cue.getRoot();
        ElementFont[] fonts = new ElementFont[styles.length];
        this.selectFonts(root, styles, fonts);
        InlineContent content = ContentBuilder.build(root, styles, vertical);

        // Rounding both edges keeps the cue inside of the area
        double available = vertical ? area.height() : area.width();
        double position = settings.getComputedPosition();
        Alignment positionAlign = settings.getComputedPositionAlign(content.isRightToLeft());
        double size = Math.min(settings.size(), getMaxSize(position, positionAlign));
        double start = switch (positionAlign) {
            case LEFT -> position;
            case RIGHT -> position - size;
            default -> position - (size / 2.0);
        };
        int left = (int) Math.round((start * available) / 100.0);
        int length = (int) Math.round(((start + size) * available) / 100.0) - left;

        CueBox box = new CueBox(settings.direction(), length, fonts);
        if (content.length > 0) this.composeLines(this.shaper.shape(content, fonts, vertical), styles, fonts, settings.align(), root, box);
        return new PlacedCue(cue, box, left);
    }

    /**
     * How high a line of text with a style is, in pixels.
     */
    public int getLineHeight(@NotNull CueStyle style) {
        return this.selectFont(style, this.fonts.getLanguage()).getLineHeight();
    }

    @NotNull
    private ElementFont selectFont(@NotNull CueStyle style, @Nullable String language) {
        return new ElementFont(this.fonts.select(style.fontFamilies, style.fontWeight, style.italic, language), style.fontSize);
    }

    /**
     * The largest size with which a cue is still completely inside of the area, in percent.
     */
    private static double getMaxSize(double position, @NotNull Alignment align) {
        return switch (align) {
            case LEFT -> 100.0 - position;
            case RIGHT -> position;
            default -> Math.min(position, 100.0 - position) * 2.0;
        };
    }

    private void selectFonts(@NotNull CueNode element, @NotNull CueStyle @NotNull [] styles, @NotNull ElementFont @NotNull [] target) {
        target[element.getIndex()] = this.selectFont(styles[element.getIndex()], element.getLanguage().isEmpty() ? this.fonts.getLanguage() : element.getLanguage());
        for (CueNode child : element.getChildren()) {
            if (child.isElement()) this.selectFonts(child, styles, target);
        }
    }

    private void composeLines(@NotNull ShapedText text, @NotNull CueStyle @NotNull [] styles, @NotNull ElementFont @NotNull [] fonts, @NotNull Alignment align, @NotNull CueNode root, @NotNull CueBox box) {
        int length = box.isVertical() ? box.getHeight() : box.getWidth();
        this.splitter.split(text, styles, length);
        LineComposer composer = new LineComposer(box, styles, fonts);
        int[] characters = text.content.characters;
        int top = 0;
        boolean rightToLeft = false;
        for (int i = 0; i < this.splitter.count; i++) {
            int start = this.splitter.starts[i];
            int end = ((i + 1) < this.splitter.count) ? this.splitter.starts[i + 1] : text.length;
            if ((start == 0) || (characters[start - 1] == InlineContent.LINE_BREAK)) rightToLeft = text.rightToLeftParagraphs.get(start);
            if ((end > start) && (characters[end - 1] == InlineContent.LINE_BREAK)) end--;
            // Spaces at the end of a line are invisible and need no space
            while ((end > start) && (characters[end - 1] == ' ') && !styles[text.content.getElement(end - 1).getIndex()].whiteSpace.breaksSpaces()) end--;
            double free = length - text.getWidth(start, end);
            Alignment lineAlign = align.resolve(rightToLeft);
            // A line that is too long always starts at its edge, otherwise its start would be invisible
            if (free < 0.0) lineAlign = Alignment.START.resolve(rightToLeft);
            double left = switch (lineAlign) {
                case LEFT -> 0.0;
                case RIGHT -> free;
                default -> free / 2.0;
            };
            top += composer.compose(text, start, end, root, left, top, rightToLeft);
        }
    }

}
