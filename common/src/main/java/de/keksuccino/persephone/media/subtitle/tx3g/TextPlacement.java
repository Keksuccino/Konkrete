package de.keksuccino.persephone.media.subtitle.tx3g;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Where the text of a sample gets drawn.<br><br>
 *
 * Files always tell a place, a size and a background, but nearly always nobody has chosen them. The program that made the file just had to write something: a track without a size, a small box in the
 * corner, tiny letters, or a black background behind the lower edge of the video that no player shows. Such subtitles look best like all others, with the style of the user. So there are two kinds:
 * <ul>
 *     <li><b>Normal subtitles</b> are at the top or bottom edge, in the middle, or in a corner. Only that counts for them. The margins are the usual ones, and the box and the background don't
 *     matter.</li>
 *     <li><b>Placed texts</b> are somewhere else, move, or have a background with a real color. Somebody made that on purpose, so everything is like in the file.</li>
 * </ul>
 *
 * @param alignment 1 to 9 like the number pad: 1 is bottom left, 5 is the middle, 9 is top right. For a placed text, that's where it is inside of its box.
 * @param box The box of a placed text in units of the script. NULL for normal subtitles.
 * @param background What gets filled with the background color, in units of the script. NULL if there is no background.
 * @param unit How many units of the script one unit of the track is high. 0 if nobody knows it, then the font size of the file means nothing.
 */
record TextPlacement(int alignment, @Nullable Area box, @Nullable Area background, double unit) {

    private static final int BOTTOM = 1;
    private static final int MIDDLE = 4;
    private static final int TOP = 7;
    /** A box that isn't higher than this part of the video only has space for a few lines, so it's a place for subtitles and not the whole video. */
    private static final double MAX_STRIP_HEIGHT = 0.3;
    /** How far a box can be away from an edge and still belongs to it, as a part of the size of the video. */
    private static final double EDGE = 0.12;
    /** How far the center of a box can be away from the one of the video. */
    private static final double MAX_CENTER_DISTANCE = 0.03;
    /** A box that is at least as wide as this part of the video doesn't change where the lines start and end. */
    private static final double MIN_FULL_WIDTH = 0.8;
    /** For moving and vertical text in files without any place, as parts of the video. */
    private static final Area DEFAULT_BOX = new Area(0.05, 0.05, 0.95, 0.95);

    /**
     * @param sampleBox The box of the sample, NULL if it has none.
     * @param width Width of the script.
     */
    @NotNull
    static TextPlacement find(@NotNull TextRegion region, @NotNull SampleEntry entry, @Nullable TextBox sampleBox, int width, int height) {
        int column = switch (entry.horizontal()) {
            case 0 -> 0;
            case -1 -> 2;
            default -> 1;
        };
        int row = switch (entry.vertical()) {
            case 0 -> TOP;
            case 1 -> MIDDLE;
            default -> BOTTOM;
        };
        boolean special = entry.scrolls() || entry.has(SampleEntry.VERTICAL_TEXT);
        Area box = findBox(region, entry, sampleBox);
        if (box == null) return special ? new TextPlacement(row + column, DEFAULT_BOX.scale(width, height), null, 0.0) : normal(row + column);
        // There is no space next to the video, so the closest edge has to be good enough
        if (box.top >= 1.0) return normal(BOTTOM + column);
        if (box.bottom <= 0.0) return normal(TOP + column);
        if ((box.left >= 1.0) || (box.right <= 0.0)) return normal(row + column);
        if (!special && !isBackgroundChosen(entry)) {
            int normalRow = findRow(box, row);
            if ((normalRow != 0) && isNormalColumn(box, column)) return normal(normalRow + column);
        }
        Area background = null;
        if ((entry.background() & 0xFF) != 0) background = entry.has(SampleEntry.FILL_REGION) ? toArea(region, 0.0, 0.0, region.width(), region.height()).clip() : box.clip();
        return new TextPlacement(row + column, box.clip().scale(width, height), (background != null) ? background.scale(width, height) : null, (region.scaleY() * height) / region.videoHeight());
    }

    private static TextPlacement normal(int alignment) {
        return new TextPlacement(alignment, null, null, 0.0);
    }

    /**
     * Finds the box of the text as parts of the video.
     *
     * @return NULL if nobody has chosen one.
     */
    @Nullable
    private static Area findBox(TextRegion region, SampleEntry entry, @Nullable TextBox sampleBox) {
        if ((region.videoWidth() <= 0.0) || (region.videoHeight() <= 0.0)) return null;
        boolean sized = (region.width() > 0.0) && (region.height() > 0.0);
        // Without a size of the track, this can only belong to the whole video
        if ((sampleBox != null) && !sampleBox.isEmpty()) return toArea(region, sampleBox.left(), sampleBox.top(), sampleBox.right(), sampleBox.bottom());
        if (!sized) return null;
        TextBox box = entry.box();
        Area track = toArea(region, 0.0, 0.0, region.width(), region.height());
        // Nobody wants a centered text at the bottom of a small box in the top left corner. That's what a program writes that doesn't know the size of the video
        boolean forgotten = (track.left == 0.0) && (track.top == 0.0) && (track.right < MIN_FULL_WIDTH) && (track.bottom < MAX_STRIP_HEIGHT) && (entry.horizontal() == 1) && (entry.vertical() == -1);
        if (forgotten) return null;
        return box.isEmpty() ? track : toArea(region, box.left(), box.top(), box.right(), box.bottom());
    }

    private static Area toArea(TextRegion region, double left, double top, double right, double bottom) {
        double x = region.x() / region.videoWidth();
        double y = region.y() / region.videoHeight();
        double scaleX = region.scaleX() / region.videoWidth();
        double scaleY = region.scaleY() / region.videoHeight();
        return new Area(x + (left * scaleX), y + (top * scaleY), x + (right * scaleX), y + (bottom * scaleY));
    }

    /**
     * If somebody has chosen the color of the background. Programs that turn SRT files into tracks write an opaque black one or a transparent one, and players never show the black one.
     */
    private static boolean isBackgroundChosen(SampleEntry entry) {
        return ((entry.background() & 0xFF) != 0) && (entry.background() != 0xFF);
    }

    /**
     * Returns the row of normal subtitles, or 0 if the box is somewhere else. A low box at an edge already decides about it, no matter where the text is inside of the box.
     *
     * @param row Where the text is inside of the box.
     */
    private static int findRow(Area box, int row) {
        boolean atTop = box.top <= EDGE;
        boolean atBottom = box.bottom >= (1.0 - EDGE);
        if ((box.bottom - box.top) <= MAX_STRIP_HEIGHT) return atBottom ? BOTTOM : (atTop ? TOP : 0);
        return switch (row) {
            case TOP -> atTop ? TOP : 0;
            case BOTTOM -> atBottom ? BOTTOM : 0;
            default -> isCentered(box.top, box.bottom) ? MIDDLE : 0;
        };
    }

    /**
     * @param column Where the text is inside of the box.
     */
    private static boolean isNormalColumn(Area box, int column) {
        return isCentered(box.left, box.right) && ((column == 1) || ((box.right - box.left) >= MIN_FULL_WIDTH));
    }

    private static boolean isCentered(double start, double end) {
        return Math.abs((start + end) - 1.0) <= (2.0 * MAX_CENTER_DISTANCE);
    }

    /**
     * 0 for the left column, 1 for the center, 2 for the right one.
     */
    int getColumn() {
        return (this.alignment - 1) % 3;
    }

    /**
     * 0 for the bottom row, 1 for the middle, 2 for the top one.
     */
    int getRow() {
        return (this.alignment - 1) / 3;
    }

    /**
     * A rectangle, either in units of the script or as parts of the video, which are 1 for its whole width and height.
     */
    record Area(double left, double top, double right, double bottom) {

        /**
         * Cuts off everything outside of the video. Only for parts of the video.
         */
        private Area clip() {
            return new Area(Math.max(this.left, 0.0), Math.max(this.top, 0.0), Math.min(this.right, 1.0), Math.min(this.bottom, 1.0));
        }

        private Area scale(double x, double y) {
            return new Area(this.left * x, this.top * y, this.right * x, this.bottom * y);
        }

        double getWidth() {
            return this.right - this.left;
        }

        double getHeight() {
            return this.bottom - this.top;
        }

    }

}
