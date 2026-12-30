package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Where a cue is and how its text is aligned (section 3.3 of the specification). All positions and sizes are percentages from 0 to 100, except for a {@link #line()} that counts lines.<br><br>
 *
 * For vertical text, the direction of the text is the vertical one: its position and its size are parts of the height, and its line is a part of the width.
 *
 * @param line NaN if it's automatic. If {@link #snapsToLines()} is true, it's the number of a line, where 0 is the first one at the top and -1 the last one at the bottom. Otherwise it's a percentage.
 * @param lineAlign Which edge of the cue is at the line. Only counts for a percentage.
 * @param position NaN if it's automatic. Then it depends on the alignment of the text, see {@link #getComputedPosition()}.
 * @param positionAlign Which edge of the cue is at the position. {@link Alignment#AUTO} if it depends on the alignment of the text.
 * @param region NULL if the cue isn't in one.
 */
public record CueSettings(@NotNull WritingDirection direction, boolean snapsToLines, double line, @NotNull Alignment lineAlign, double position, @NotNull Alignment positionAlign, double size, @NotNull Alignment align, @Nullable VttRegion region) {

    /** What a cue without any settings has. */
    public static final CueSettings DEFAULT = new CueSettings(WritingDirection.HORIZONTAL, true, Double.NaN, Alignment.START, Double.NaN, Alignment.AUTO, 100.0, Alignment.CENTER, null);

    /**
     * @param text What stands behind the times of a cue.
     * @param regions All regions of the file in their order. If several have the same ID, the last one wins.
     */
    @NotNull
    static CueSettings parse(@NotNull String text, @NotNull List<VttRegion> regions) {
        if (text.isBlank()) return DEFAULT;
        Builder builder = new Builder(regions);
        SettingReader.read(text, builder::set);
        return new CueSettings(builder.direction, builder.snapsToLines, builder.line, builder.lineAlign, builder.position, builder.positionAlign, builder.size, builder.align, builder.region);
    }

    /**
     * The position with a number in any case.
     */
    public double getComputedPosition() {
        if (!Double.isNaN(this.position)) return this.position;
        return switch (this.align) {
            case LEFT -> 0.0;
            case RIGHT -> 100.0;
            default -> 50.0;
        };
    }

    /**
     * Which edge of the cue is at its position.
     *
     * @param rightToLeft If the text of the cue starts with a letter that gets read from right to left.
     * @return {@link Alignment#LEFT}, {@link Alignment#CENTER} or {@link Alignment#RIGHT}. For vertical text, the left side stands for the top.
     */
    @NotNull
    public Alignment getComputedPositionAlign(boolean rightToLeft) {
        if (this.positionAlign != Alignment.AUTO) return this.positionAlign;
        return this.align.resolve(rightToLeft);
    }

    /**
     * The direction of the lines of text.
     */
    public enum WritingDirection {

        HORIZONTAL,
        /** From top to bottom, and the next line is on the left, like in Japanese. */
        VERTICAL_GROWING_LEFT,
        /** From top to bottom, and the next line is on the right, like in Mongolian. */
        VERTICAL_GROWING_RIGHT;

        public boolean isVertical() {
            return this != HORIZONTAL;
        }

    }

    /**
     * For lines, positions and text. Not all of them have all values.
     */
    public enum Alignment {

        AUTO,
        START,
        CENTER,
        END,
        LEFT,
        RIGHT;

        /**
         * Turns the start and the end into the left and the right side.
         */
        @NotNull
        public Alignment resolve(boolean rightToLeft) {
            return switch (this) {
                case START -> rightToLeft ? RIGHT : LEFT;
                case END -> rightToLeft ? LEFT : RIGHT;
                default -> this;
            };
        }

    }

    /**
     * Applies one setting after the other, because the order matters: a cue leaves its region as soon as it gets a place of its own, but it's back if the region comes later.
     */
    private static final class Builder {

        private final List<VttRegion> regions;
        private WritingDirection direction = DEFAULT.direction;
        private boolean snapsToLines = DEFAULT.snapsToLines;
        private double line = DEFAULT.line;
        private Alignment lineAlign = DEFAULT.lineAlign;
        private double position = DEFAULT.position;
        private Alignment positionAlign = DEFAULT.positionAlign;
        private double size = DEFAULT.size;
        private Alignment align = DEFAULT.align;
        @Nullable
        private VttRegion region;

        private Builder(@NotNull List<VttRegion> regions) {
            this.regions = regions;
        }

        private void set(@NotNull String name, @NotNull String value) {
            switch (name) {
                case "region" -> this.region = this.findRegion(value);
                case "vertical" -> {
                    if (value.equals("rl")) this.direction = WritingDirection.VERTICAL_GROWING_LEFT;
                    if (value.equals("lr")) this.direction = WritingDirection.VERTICAL_GROWING_RIGHT;
                    if (this.direction.isVertical()) this.region = null;
                }
                case "line" -> this.setLine(value);
                case "position" -> this.setPosition(value);
                case "size" -> {
                    double size = SettingReader.readPercentage(value);
                    if (Double.isNaN(size)) return;
                    this.size = size;
                    if (size != 100.0) this.region = null;
                }
                case "align" -> {
                    switch (value) {
                        case "start" -> this.align = Alignment.START;
                        case "center" -> this.align = Alignment.CENTER;
                        case "end" -> this.align = Alignment.END;
                        case "left" -> this.align = Alignment.LEFT;
                        case "right" -> this.align = Alignment.RIGHT;
                        default -> {
                        }
                    }
                }
                default -> {
                }
            }
        }

        @Nullable
        private VttRegion findRegion(@NotNull String id) {
            for (int i = this.regions.size() - 1; i >= 0; i--) {
                if (this.regions.get(i).id().equals(id)) return this.regions.get(i);
            }
            return null;
        }

        private void setLine(@NotNull String value) {
            int comma = value.indexOf(',');
            String number = (comma < 0) ? value : value.substring(0, comma);
            boolean percentage = number.endsWith("%");
            boolean negative = !percentage && number.startsWith("-");
            double line = percentage ? SettingReader.readPercentage(number) : SettingReader.readNumber(negative ? number.substring(1) : number);
            if (Double.isNaN(line)) return;
            if (comma >= 0) {
                switch (value.substring(comma + 1)) {
                    case "start" -> this.lineAlign = Alignment.START;
                    case "center" -> this.lineAlign = Alignment.CENTER;
                    case "end" -> this.lineAlign = Alignment.END;
                    default -> {
                        return;
                    }
                }
            }
            this.line = negative ? -line : line;
            this.snapsToLines = !percentage;
            this.region = null;
        }

        private void setPosition(@NotNull String value) {
            int comma = value.indexOf(',');
            double position = SettingReader.readPercentage((comma < 0) ? value : value.substring(0, comma));
            if (Double.isNaN(position)) return;
            if (comma >= 0) {
                switch (value.substring(comma + 1)) {
                    case "line-left" -> this.positionAlign = Alignment.LEFT;
                    case "center" -> this.positionAlign = Alignment.CENTER;
                    case "line-right" -> this.positionAlign = Alignment.RIGHT;
                    default -> {
                        return;
                    }
                }
            }
            this.position = position;
        }

    }

}
