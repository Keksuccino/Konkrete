package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.NotNull;

/**
 * A part of the video that several cues share (section 3.4 of the specification). All positions and the width are percentages from 0 to 100.
 *
 * @param lines How many lines fit into it.
 * @param anchorX The point of the region that is at {@code viewportX} and {@code viewportY} of the video.
 * @param scrollsUp If every new cue moves the ones before it up, like in live captions.
 */
public record VttRegion(@NotNull String id, double width, int lines, double anchorX, double anchorY, double viewportX, double viewportY, boolean scrollsUp) {

    /** More lines than this never fit on a screen, but the numbers in a file can be anything. */
    private static final int MAX_LINES = 1000;

    /**
     * @param text The lines of a region block after its first one.
     */
    @NotNull
    static VttRegion parse(@NotNull String text) {
        Builder builder = new Builder();
        SettingReader.read(text, builder::set);
        return new VttRegion(builder.id, builder.width, builder.lines, builder.anchor[0], builder.anchor[1], builder.viewportAnchor[0], builder.viewportAnchor[1], builder.scrollsUp);
    }

    /**
     * Starts with the default values.
     */
    private static final class Builder {

        private String id = "";
        private double width = 100.0;
        private int lines = 3;
        private double[] anchor = {0.0, 100.0};
        private double[] viewportAnchor = {0.0, 100.0};
        private boolean scrollsUp;

        private void set(@NotNull String name, @NotNull String value) {
            switch (name) {
                case "id" -> this.id = value;
                case "width" -> {
                    double width = SettingReader.readPercentage(value);
                    if (!Double.isNaN(width)) this.width = width;
                }
                case "lines" -> {
                    if (SettingReader.isNumber(value)) this.lines = (int) Math.min(MAX_LINES, Double.parseDouble(value));
                }
                case "regionanchor" -> this.anchor = readPoint(value, this.anchor);
                case "viewportanchor" -> this.viewportAnchor = readPoint(value, this.viewportAnchor);
                case "scroll" -> {
                    if (value.equals("up")) this.scrollsUp = true;
                }
                default -> {
                }
            }
        }

        private static double @NotNull [] readPoint(@NotNull String value, double @NotNull [] old) {
            int comma = value.indexOf(',');
            if (comma < 0) return old;
            double x = SettingReader.readPercentage(value.substring(0, comma));
            double y = SettingReader.readPercentage(value.substring(comma + 1));
            return (Double.isNaN(x) || Double.isNaN(y)) ? old : new double[] {x, y};
        }

    }

}
