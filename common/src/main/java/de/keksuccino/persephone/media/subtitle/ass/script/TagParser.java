package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Compiles the blocks of tags in the text of an event.<br><br>
 *
 * Tags are only recognized by how they start, so everything behind the name is an argument: {@code \b1} has the argument "1", and {@code \blah} is the tag {@code \b} with the argument "lah", which is 0. That's why the order in which
 * the names get compared is important: longer names have to come before the shorter ones that they start with.<br><br>
 *
 * A new tag needs three things: a constant in {@link AssTagType} that describes it, a case in here that turns its arguments into an {@link AssTag}, and a case in the {@code TagInterpreter} of the renderer that applies it.
 */
final class TagParser {

    private final LineParser line;
    private final AssScript script;
    private final byte[] data;
    private final int end;
    private final TagArguments arguments;
    /** The animation that new tags belong to, or NULL. */
    @Nullable
    private Animation animation;

    private int wrapStyle;
    /** The value of {@code \p}, 0 for text. */
    private int drawingScale;
    private double drawingOffset;
    // Tags that only count the first time
    private boolean aligned;
    private boolean positioned;
    private boolean faded;
    private boolean hasOrigin;
    private boolean hasShapeClip;
    private boolean animated;

    /**
     * @param line Gets all tags.
     * @param end Where the text ends.
     * @param wrapStyle The wrap style before the first tag.
     */
    TagParser(@NotNull LineParser line, @NotNull AssScript script, byte @NotNull [] data, int end, int wrapStyle) {
        this.line = line;
        this.script = script;
        this.data = data;
        this.end = end;
        this.arguments = new TagArguments(data, end);
        this.wrapStyle = wrapStyle;
    }

    int getWrapStyle() {
        return this.wrapStyle;
    }

    /**
     * If what follows is a drawing and no text.
     */
    boolean isDrawing() {
        return this.drawingScale > 0;
    }

    /**
     * See {@link AssDrawing#scale()}.
     */
    double getDrawingScale() {
        return getDrawingScale(this.drawingScale);
    }

    /**
     * See {@link AssDrawing#baselineOffset()}.
     */
    int getDrawingOffset() {
        return (int) this.drawingOffset;
    }

    /**
     * If there was a tag that changes something during the event.
     */
    boolean isAnimated() {
        return this.animated;
    }

    /**
     * Compiles everything between two braces.
     *
     * @param end Position of the closing brace.
     */
    void parseBlock(int position, int end) {
        this.parseTags(position, end);
        this.endAnimation();
    }

    /**
     * Reads a block of tags, or the ones inside of an animation. Text that isn't a tag gets skipped.
     *
     * @param end Position of what closes the block, or of the spaces in front of it.
     */
    private void parseTags(int position, int end) {
        while (position < end) {
            while ((position < end) && (this.data[position] != '\\')) position++;
            if (position == end) return;
            position = FieldReader.skipSpaces(this.data, position + 1, end);
            int nameEnd = position;
            while ((nameEnd < end) && (this.data[nameEnd] != '(') && (this.data[nameEnd] != '\\')) nameEnd++;
            if (nameEnd == position) continue;
            int next = this.arguments.readParentheses(nameEnd, end);
            position = this.parseTag(position, nameEnd, next, end);
        }
    }

    private boolean matches(int position, String name) {
        return LineParser.startsWith(this.data, position, this.end, name);
    }

    /**
     * If the tag has this name. Everything behind the name becomes an argument then, after the ones in parentheses. {@link #matches} is for tags where nothing behind the name counts.
     */
    private boolean readName(int position, int nameEnd, String name) {
        if (!this.matches(position, name)) return false;
        this.arguments.add(position + name.length(), nameEnd);
        return true;
    }

    /**
     * Compiles one tag.
     *
     * @param next Position after the tag and its parentheses.
     * @return Where the next tag can start.
     */
    private int parseTag(int position, int nameEnd, int next, int end) {
        TagArguments arguments = this.arguments;
        switch (this.data[position]) {
            case 'x' -> {
                if (this.readName(position, nameEnd, "xbord")) {
                    this.addNumber(AssTagType.BORDER_X);
                } else if (this.readName(position, nameEnd, "xshad")) {
                    this.addNumber(AssTagType.SHADOW_X);
                }
            }
            case 'y' -> {
                if (this.readName(position, nameEnd, "ybord")) {
                    this.addNumber(AssTagType.BORDER_Y);
                } else if (this.readName(position, nameEnd, "yshad")) {
                    this.addNumber(AssTagType.SHADOW_Y);
                }
            }
            case 'f' -> this.parseFontTag(position, nameEnd);
            case 'i' -> {
                if (this.matches(position, "iclip")) {
                    this.addClip(AssTagType.INVERSE_CLIP, AssTagType.INVERSE_SHAPE_CLIP);
                } else if (this.readName(position, nameEnd, "i")) {
                    this.addSwitch(AssTagType.ITALIC);
                }
            }
            case 'b' -> this.parseBorderTag(position, nameEnd);
            case 'm' -> {
                if (this.matches(position, "move")) this.addMovement();
            }
            case 'a' -> this.parseAlphaTag(position, nameEnd);
            case 'p' -> {
                if (this.matches(position, "pos")) {
                    if ((arguments.getCount() == 2) && !this.positioned) {
                        this.positioned = true;
                        this.addTag(AssTag.of(AssTagType.POSITION, arguments.getDouble(0), arguments.getDouble(1)));
                    }
                } else if (this.readName(position, nameEnd, "pbo")) {
                    this.drawingOffset = arguments.getDouble(0);
                } else if (this.readName(position, nameEnd, "p")) {
                    this.drawingScale = Math.max(0, arguments.getInt(0));
                }
            }
            case 'o' -> {
                if (this.matches(position, "org") && (arguments.getCount() == 2) && !this.hasOrigin) {
                    this.hasOrigin = true;
                    this.addTag(AssTag.of(AssTagType.ORIGIN, arguments.getDouble(0), arguments.getDouble(1)));
                }
            }
            case 't' -> {
                return this.parseAnimation(next, end);
            }
            case 'c' -> {
                if (this.matches(position, "clip")) {
                    this.addClip(AssTagType.CLIP, AssTagType.SHAPE_CLIP);
                } else if (this.readName(position, nameEnd, "c")) {
                    this.addColor(AssTagType.PRIMARY_COLOR);
                }
            }
            case '1' -> this.parseColorTag(position, nameEnd, AssTagType.PRIMARY_COLOR, AssTagType.PRIMARY_ALPHA);
            case '2' -> this.parseColorTag(position, nameEnd, AssTagType.SECONDARY_COLOR, AssTagType.SECONDARY_ALPHA);
            case '3' -> this.parseColorTag(position, nameEnd, AssTagType.BORDER_COLOR, AssTagType.BORDER_ALPHA);
            case '4' -> this.parseColorTag(position, nameEnd, AssTagType.SHADOW_COLOR, AssTagType.SHADOW_ALPHA);
            case 'r' -> {
                arguments.add(position + 1, nameEnd);
                this.addTag(AssTag.ofStyle((arguments.getCount() > 0) ? this.script.findStyle(this.data, arguments.getStart(0), arguments.getEnd(0)) : null));
            }
            case 'k', 'K' -> this.parseKaraokeTag(position, nameEnd);
            case 's' -> {
                if (this.readName(position, nameEnd, "shad")) {
                    this.addNumber(AssTagType.SHADOW);
                } else if (this.readName(position, nameEnd, "s")) {
                    this.addSwitch(AssTagType.STRIKEOUT);
                }
            }
            case 'u' -> {
                arguments.add(position + 1, nameEnd);
                this.addSwitch(AssTagType.UNDERLINE);
            }
            case 'q' -> {
                arguments.add(position + 1, nameEnd);
                int value = arguments.getInt(0);
                this.wrapStyle = ((arguments.getCount() > 0) && (value >= 0) && (value <= 3)) ? value : this.script.getWrapStyle();
            }
            default -> {
            }
        }
        return next;
    }

    private void parseFontTag(int position, int nameEnd) {
        TagArguments arguments = this.arguments;
        if (this.readName(position, nameEnd, "fax")) {
            this.addNumber(AssTagType.SHEAR_X);
        } else if (this.readName(position, nameEnd, "fay")) {
            this.addNumber(AssTagType.SHEAR_Y);
        } else if (this.readName(position, nameEnd, "fscx")) {
            this.addScale(AssTagType.SCALE_X);
        } else if (this.readName(position, nameEnd, "fscy")) {
            this.addScale(AssTagType.SCALE_Y);
        } else if (this.matches(position, "fsc")) {
            // Goes back to the style, no matter which arguments it has
            this.addTag(AssTag.of(AssTagType.SCALE_X));
            this.addTag(AssTag.of(AssTagType.SCALE_Y));
        } else if (this.readName(position, nameEnd, "fsp")) {
            this.addNumber(AssTagType.SPACING);
        } else if (this.readName(position, nameEnd, "fs")) {
            int first = (arguments.getCount() > 0) ? this.data[arguments.getStart(0)] : 0;
            this.addNumber(((first == '+') || (first == '-')) ? AssTagType.FONT_SIZE_CHANGE : AssTagType.FONT_SIZE);
        } else if (this.readName(position, nameEnd, "frx")) {
            this.addNumber(AssTagType.ROTATION_X);
        } else if (this.readName(position, nameEnd, "fry")) {
            this.addNumber(AssTagType.ROTATION_Y);
        } else if (this.readName(position, nameEnd, "frz") || this.readName(position, nameEnd, "fr")) {
            this.addNumber(AssTagType.ROTATION_Z);
        } else if (this.readName(position, nameEnd, "fn")) {
            this.addTag(AssTag.ofFont(arguments.getFontName()));
        } else if (this.matches(position, "fad")) {
            this.addFade();
        } else if (this.readName(position, nameEnd, "fe")) {
            this.addTag((arguments.getCount() > 0) ? AssTag.of(AssTagType.ENCODING, arguments.getInt(0)) : AssTag.of(AssTagType.ENCODING));
        }
    }

    private void parseBorderTag(int position, int nameEnd) {
        TagArguments arguments = this.arguments;
        if (this.readName(position, nameEnd, "blur")) {
            this.addNumber(AssTagType.BLUR);
        } else if (this.readName(position, nameEnd, "bord")) {
            this.addNumber(AssTagType.BORDER);
        } else if (this.readName(position, nameEnd, "be")) {
            this.addNumber(AssTagType.EDGE_BLUR);
        } else if (this.readName(position, nameEnd, "b")) {
            int value = arguments.getInt(0);
            if ((arguments.getCount() > 0) && ((value == 0) || (value == 1) || (value >= 100))) {
                this.addTag(AssTag.of(AssTagType.WEIGHT, (value >= 100) ? value : ((value == 1) ? 700 : 400)));
            } else {
                this.addTag(AssTag.of(AssTagType.WEIGHT));
            }
        }
    }

    private void parseAlphaTag(int position, int nameEnd) {
        TagArguments arguments = this.arguments;
        if (this.readName(position, nameEnd, "alpha")) {
            this.addAlpha(AssTagType.ALPHA);
            return;
        }
        boolean numberPad = this.readName(position, nameEnd, "an");
        if (!numberPad) arguments.add(position + 1, nameEnd);
        if (this.aligned) return;
        this.aligned = true;
        int value = arguments.getInt(0);
        if ((value < 1) || (value > (numberPad ? 9 : 11))) {
            this.addTag(AssTag.of(AssTagType.ALIGNMENT));
        } else if (numberPad) {
            this.addTag(AssTag.of(AssTagType.ALIGNMENT, value));
        } else {
            // The old numbers have bits: 1 to 3 is the column, 4 means at the top, 8 in the middle. The ones without a column are at the top left.
            int column = value & 3;
            this.addTag(AssTag.of(AssTagType.ALIGNMENT, (column == 0) ? 7 : (((value & 4) != 0) ? (6 + column) : (((value & 8) != 0) ? (3 + column) : column))));
        }
    }

    private void parseColorTag(int position, int nameEnd, AssTagType color, AssTagType alpha) {
        byte type = this.data[Math.min(position + 1, this.end - 1)];
        if (type == 'c') {
            this.arguments.add(position + 2, nameEnd);
            this.addColor(color);
        } else if (type == 'a') {
            this.arguments.add(position + 2, nameEnd);
            this.addAlpha(alpha);
        }
    }

    private void parseKaraokeTag(int position, int nameEnd) {
        AssTagType type;
        if (this.readName(position, nameEnd, "kt")) {
            type = AssTagType.KARAOKE_START;
        } else if (this.readName(position, nameEnd, "kf") || this.readName(position, nameEnd, "K")) {
            type = AssTagType.KARAOKE_FILL;
        } else if (this.readName(position, nameEnd, "ko")) {
            type = AssTagType.KARAOKE_BORDER;
        } else {
            this.arguments.add(position + 1, nameEnd);
            type = AssTagType.KARAOKE;
        }
        // The numbers are hundredths of a second
        double value = (this.arguments.getCount() > 0) ? this.arguments.getDouble(0) : ((type == AssTagType.KARAOKE_START) ? 0.0 : 100.0);
        this.animated = true;
        this.addTag(AssTag.of(type, (int) (value * 10.0)));
    }

    /**
     * Compiles {@code \t}. The parentheses usually have all animated tags in them, but the first closing one ends them, also if it belongs to a tag inside.
     */
    private int parseAnimation(int next, int end) {
        TagArguments arguments = this.arguments;
        int numbers = arguments.getCount() - 1;
        int startTime = 0;
        int endTime = 0;
        double acceleration = 1.0;
        if (numbers == 3) {
            startTime = arguments.getInt(0);
            endTime = arguments.getInt(1);
            acceleration = arguments.getDouble(2);
        } else if (numbers == 2) {
            startTime = (int) arguments.getDouble(0);
            endTime = (int) arguments.getDouble(1);
        } else if (numbers == 1) {
            acceleration = arguments.getDouble(0);
        }
        boolean nested = this.animation != null;
        // Inside of another animation, only the times change for everything that follows. That's the same as if the other one ends here.
        this.endAnimation();
        this.animation = new Animation(startTime, endTime, acceleration);
        if ((numbers < 0) || (numbers > 3) || !arguments.hasTags()) {
            if (!nested) this.endAnimation();
            return next;
        }
        int tagsStart = arguments.getStart(numbers);
        int tagsEnd = arguments.getEnd(numbers);
        // Without a closing parenthesis, all other tags of the block belong to the animation
        if (tagsEnd == end) return tagsStart;
        this.parseTags(tagsStart, tagsEnd);
        this.endAnimation();
        return next;
    }

    private void endAnimation() {
        if (this.animation == null) return;
        Animation animation = this.animation;
        this.animation = null;
        if (!animation.tags.isEmpty()) this.animated = true;
        this.addTag(AssTag.ofAnimation(animation.start, animation.end, animation.acceleration, animation.tags.toArray(new AssTag[0])));
    }

    private void addTag(AssTag tag) {
        if (this.animation != null) {
            this.animation.tags.add(tag);
        } else {
            this.line.add(tag);
        }
    }

    private void addNumber(AssTagType type) {
        this.addTag((this.arguments.getCount() > 0) ? AssTag.of(type, this.arguments.getDouble(0)) : AssTag.of(type));
    }

    private void addScale(AssTagType type) {
        this.addTag((this.arguments.getCount() > 0) ? AssTag.of(type, this.arguments.getDouble(0) / 100.0) : AssTag.of(type));
    }

    /**
     * Adds a tag that can only be on or off.
     */
    private void addSwitch(AssTagType type) {
        int value = this.arguments.getInt(0);
        this.addTag(((this.arguments.getCount() > 0) && ((value == 0) || (value == 1))) ? AssTag.of(type, value) : AssTag.of(type));
    }

    private void addColor(AssTagType type) {
        this.addTag((this.arguments.getCount() > 0) ? AssTag.of(type, this.arguments.getHexadecimal(0) & 0xFFFFFF) : AssTag.of(type));
    }

    private void addAlpha(AssTagType type) {
        this.addTag((this.arguments.getCount() > 0) ? AssTag.of(type, Integer.toUnsignedLong(this.arguments.getHexadecimal(0))) : AssTag.of(type));
    }

    private void addMovement() {
        TagArguments arguments = this.arguments;
        if (((arguments.getCount() != 4) && (arguments.getCount() != 6)) || this.positioned) return;
        this.positioned = true;
        double startX = arguments.getDouble(0);
        double startY = arguments.getDouble(1);
        double endX = arguments.getDouble(2);
        double endY = arguments.getDouble(3);
        if ((startX == endX) && (startY == endY)) {
            this.addTag(AssTag.of(AssTagType.POSITION, startX, startY));
            return;
        }
        int startTime = 0;
        int endTime = 0;
        if (arguments.getCount() == 6) {
            startTime = Math.min(arguments.getInt(4), arguments.getInt(5));
            endTime = Math.max(arguments.getInt(4), arguments.getInt(5));
        }
        this.animated = true;
        this.addTag(AssTag.of(AssTagType.MOVEMENT, startX, startY, endX, endY, startTime, endTime));
    }

    private void addFade() {
        TagArguments arguments = this.arguments;
        boolean simple = arguments.getCount() == 2;
        if ((!simple && (arguments.getCount() != 7)) || this.faded) return;
        this.faded = true;
        if (simple) {
            int in = arguments.getInt(0);
            int out = arguments.getInt(1);
            // Many scripts have a fade without any length, which does nothing
            if ((in <= 0) && (out <= 0)) return;
            this.addTag(AssTag.of(AssTagType.FADE, 255, 0, 255, -1, in, out, -1));
        } else {
            double[] values = new double[7];
            for (int i = 0; i < values.length; i++) values[i] = arguments.getInt(i);
            this.addTag(AssTag.of(AssTagType.FADE, values));
        }
        this.animated = true;
    }

    private void addClip(AssTagType rectangle, AssTagType shape) {
        TagArguments arguments = this.arguments;
        int count = arguments.getCount();
        if (count == 4) {
            this.addTag(AssTag.of(rectangle, arguments.getInt(0), arguments.getInt(1), arguments.getInt(2), arguments.getInt(3)));
        } else if (((count == 1) || (count == 2)) && !this.hasShapeClip) {
            this.hasShapeClip = true;
            double scale = getDrawingScale((count == 2) ? arguments.getInt(0) : 1);
            this.addTag(AssTag.ofShape(shape, this.script.getDrawings().get(this.data, arguments.getStart(count - 1), arguments.getEnd(count - 1)), scale));
        }
    }

    /**
     * The coordinates of drawings are divided by a power of 2.
     *
     * @param value The number in the script. 1 means that nothing gets divided. The power is a 32-bit number, so what doesn't fit repeats, and the highest bit makes it negative, which means that nothing is visible.
     */
    private static double getDrawingScale(int value) {
        int divisor = 1 << (value - 1);
        return (divisor > 0) ? (1.0 / divisor) : 0.0;
    }

    /**
     * An animation that isn't complete yet.
     */
    private static final class Animation {

        private final int start;
        private final int end;
        private final double acceleration;
        private final List<AssTag> tags = new ArrayList<>();

        private Animation(int start, int end, double acceleration) {
            this.start = start;
            this.end = end;
            this.acceleration = acceleration;
        }

    }

}
