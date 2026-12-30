package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads the property {@code background-image}. The only images that work are linear gradients, because a WebVTT file isn't allowed to load anything.
 */
final class GradientParser {

    private static final int MAX_STOPS = 64;

    private GradientParser() {
    }

    /**
     * Reads one image.
     *
     * @return NULL if it's no image at all. An image that doesn't work only removes the one that was there before.
     */
    @Nullable
    static StyleChange parse(@NotNull TokenReader tokens) {
        CssToken token = tokens.nextAfterSpaces();
        if (token.isWord("none") || token.is(Type.UNUSABLE)) return (style, context) -> style.backgroundGradient = null;
        if (!token.is(Type.FUNCTION)) return null;
        String name = token.text().toLowerCase(Locale.ROOT);
        TokenReader content = tokens.readBlock(token);
        if (name.equals("linear-gradient") || name.equals("repeating-linear-gradient")) return parseLinear(content, name.startsWith("repeating"));
        boolean image = name.endsWith("-gradient") || name.equals("url") || name.endsWith("image-set") || name.endsWith("image");
        return image ? ((style, context) -> style.backgroundGradient = null) : null;
    }

    @Nullable
    private static StyleChange parseLinear(@NotNull TokenReader tokens, boolean repeats) {
        // From the top to the bottom
        double angle = Math.PI;
        int cornerX = 0;
        int cornerY = 0;
        TokenReader first = tokens.readUntil(Type.COMMA);
        CssToken start = first.nextAfterSpaces();
        if (start.is(Type.DIMENSION) || start.is(Type.NUMBER)) {
            double turns = ColorParser.toTurns(start);
            // Only 0 works without a unit
            if (Double.isNaN(turns) || (start.is(Type.NUMBER) && (start.number() != 0.0)) || !first.isFinished()) return null;
            angle = turns * 2.0 * Math.PI;
        } else if (start.isWord("to")) {
            while (!first.isFinished()) {
                CssToken side = first.next();
                int x = side.isWord("right") ? 1 : (side.isWord("left") ? -1 : 0);
                int y = side.isWord("bottom") ? 1 : (side.isWord("top") ? -1 : 0);
                if (((x == 0) && (y == 0)) || ((x != 0) && (cornerX != 0)) || ((y != 0) && (cornerY != 0))) return null;
                cornerX += x;
                cornerY += y;
            }
            if ((cornerX == 0) && (cornerY == 0)) return null;
            if ((cornerX == 0) || (cornerY == 0)) {
                angle = Math.atan2(cornerX, -cornerY);
                cornerX = 0;
                cornerY = 0;
            }
        } else {
            tokens.restart();
            return createChange(tokens, angle, 0, 0, repeats);
        }
        tokens.next();
        return createChange(tokens, angle, cornerX, cornerY, repeats);
    }

    /**
     * Reads the colors.
     */
    @Nullable
    private static StyleChange createChange(@NotNull TokenReader tokens, double angle, int cornerX, int cornerY, boolean repeats) {
        List<CssColor> colors = new ArrayList<>();
        List<CssLength> places = new ArrayList<>();
        while (!tokens.isFinished()) {
            TokenReader stop = tokens.readUntil(Type.COMMA);
            tokens.next();
            CssColor color = ColorParser.parse(stop);
            if (color == null) {
                // A place without a color moves the middle between two colors. The difference is too small to care about it
                if ((LengthParser.parse(stop, true, true) == null) || !stop.isFinished()) return null;
                continue;
            }
            int count = 0;
            while (!stop.isFinished()) {
                CssLength place = LengthParser.parse(stop, true, true);
                if ((place == null) || (++count > 2)) return null;
                colors.add(color);
                places.add(place);
            }
            if (count > 0) continue;
            colors.add(color);
            places.add(null);
        }
        if ((colors.size() < 2) || (colors.size() > MAX_STOPS)) return null;
        return (style, context) -> {
            List<Gradient.Stop> stops = new ArrayList<>(colors.size());
            for (int i = 0; i < colors.size(); i++) {
                CssLength place = places.get(i);
                if (place == null) {
                    stops.add(new Gradient.Stop(colors.get(i), Double.NaN, 0.0));
                    continue;
                }
                double pixels = place.toPixels(new CssLength.Context(context.viewport(), context.fontSize(), 0.0));
                double complete = place.toPixels(new CssLength.Context(context.viewport(), context.fontSize(), 1.0));
                stops.add(new Gradient.Stop(colors.get(i), complete - pixels, pixels));
            }
            style.backgroundGradient = new Gradient(angle, cornerX, cornerY, stops, repeats);
        };
    }

}
