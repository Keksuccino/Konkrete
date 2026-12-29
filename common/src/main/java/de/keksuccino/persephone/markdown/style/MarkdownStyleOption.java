package de.keksuccino.persephone.markdown.style;

import de.keksuccino.persephone.rendering.DrawableColor;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.function.IntSupplier;

/**
 * One value of a {@link MarkdownStyle}, like a color, a size or a mode. The fields of the style have a type with its own getter and setter, like {@link FloatOption#get()} and
 * {@link FloatOption#set(float)}. That's all most code needs, because the renderer notices every change on its own.<br><br>
 *
 * Menus and saved data can handle the options of all types the same way: {@link #getKey()} is the name, {@link #getGroup()} is the group to show it in, {@link #getType()} tells which values it has,
 * and {@link #getValue()} and {@link #setValue(Object)} read and change it.
 */
public abstract class MarkdownStyleOption<T> {

    private final MarkdownStyle style;
    private final String key;
    private final Group group;
    private final Impact impact;

    protected MarkdownStyleOption(@NotNull MarkdownStyle style, @NotNull String key, @NotNull Group group, @NotNull Impact impact) {
        this.style = style;
        this.key = key;
        this.group = group;
        this.impact = impact;
        style.register(this);
    }

    /**
     * Returns the name of the option, which is unique in its style and never changes, so it can identify the option in saved data.
     */
    @NotNull
    public String getKey() {
        return this.key;
    }

    @NotNull
    public Group getGroup() {
        return this.group;
    }

    /**
     * Returns how much work a renderer has after the option changed. It does that work on its own.
     */
    @NotNull
    public Impact getImpact() {
        return this.impact;
    }

    @NotNull
    public abstract Type getType();

    /**
     * Returns the current value, for code that handles all options the same way. It's NULL for colors and fonts that are unset.<br>
     * Don't save colors that {@linkplain ColorOption#isFollowing() follow} something, like the theme. This only returns the color they have right now, so they would be fixed colors after loading them.
     */
    public abstract T getValue();

    /**
     * Sets the value, for code that handles all options the same way. Colors stop following the theme then.
     *
     * @param value NULL unsets fonts and {@linkplain ColorOption#isOptional() optional} colors.
     * @throws NullPointerException If the value is NULL and the option can't be unset.
     */
    public abstract void setValue(T value);

    /**
     * Returns the value the option has in the given look, without changing anything. It's NULL for colors and fonts that are unset in the look. For a color that follows the theme, it's the color
     * the theme has right now.
     */
    public abstract T getLookValue(@NotNull MarkdownLook look);

    /**
     * Sets the option to the value it has in the given look, for example to reset it. Colors that follow the theme in that look do it again after this.
     */
    public void applyLook(@NotNull MarkdownLook look) {
        this.setValue(this.getLookValue(look));
    }

    protected void changed() {
        this.style.onOptionChanged(this);
    }

    public enum Type {

        BOOLEAN,
        FLOAT,
        COLOR,
        ENUM,
        FONT

    }

    /**
     * The part of the text an option belongs to.
     */
    public enum Group {

        TEXT,
        HEADLINES,
        LISTS,
        LINKS,
        CODE,
        QUOTES,
        CALLOUTS,
        TABLES,
        IMAGES,
        SEPARATORS

    }

    /**
     * How much work a renderer has after an option changed, from the least to the most. It does that on its own before the next frame, so code that only changes options has nothing to do with this.
     */
    public enum Impact {

        /** Nothing, because the value only gets read while drawing. */
        DRAW,
        /** Every visible word needs a new text component, because the value is a part of its color or its format. */
        COMPONENTS,
        /** All lines have to wrap again, because the value changes the size or the position of something. */
        LAYOUT,
        /** The whole text has to get read and measured again, because the value changes how wide words are. Also includes {@link #LAYOUT}. */
        PARSE

    }

    public static final class BooleanOption extends MarkdownStyleOption<Boolean> {

        private final boolean classicValue;
        private final boolean pixelValue;
        private final boolean neutralValue;
        private boolean value;

        BooleanOption(@NotNull MarkdownStyle style, @NotNull String key, @NotNull Group group, @NotNull Impact impact, boolean classicValue, boolean pixelValue, boolean neutralValue) {
            super(style, key, group, impact);
            this.classicValue = classicValue;
            this.pixelValue = pixelValue;
            this.neutralValue = neutralValue;
            this.value = classicValue;
        }

        public boolean get() {
            return this.value;
        }

        public void set(boolean value) {
            if (this.value == value) return;
            this.value = value;
            this.changed();
        }

        public boolean getLook(@NotNull MarkdownLook look) {
            return (look == MarkdownLook.PIXEL) ? this.pixelValue : (look == MarkdownLook.NEUTRAL) ? this.neutralValue : this.classicValue;
        }

        @Override
        public @NotNull Type getType() {
            return Type.BOOLEAN;
        }

        @Override
        public Boolean getValue() {
            return this.value;
        }

        @Override
        public void setValue(Boolean value) {
            this.set(value);
        }

        @Override
        public Boolean getLookValue(@NotNull MarkdownLook look) {
            return this.getLook(look);
        }

    }

    public static final class FloatOption extends MarkdownStyleOption<Float> {

        private final float classicValue;
        private final float pixelValue;
        private final float neutralValue;
        private final float minimum;
        private float value;

        FloatOption(@NotNull MarkdownStyle style, @NotNull String key, @NotNull Group group, @NotNull Impact impact, float minimum, float classicValue, float pixelValue, float neutralValue) {
            super(style, key, group, impact);
            this.minimum = minimum;
            this.classicValue = classicValue;
            this.pixelValue = pixelValue;
            this.neutralValue = neutralValue;
            this.value = classicValue;
        }

        public float get() {
            return this.value;
        }

        /**
         * Sets the value. A value below the {@linkplain #getMinimum() minimum} of the option becomes the minimum. Values that are not finite get ignored.
         */
        public void set(float value) {
            if (!Float.isFinite(value)) return;
            value = Math.max(this.minimum, value);
            if (this.value == value) return;
            this.value = value;
            this.changed();
        }

        /**
         * Returns the smallest value the option takes, or negative infinity if it takes every value.
         */
        public float getMinimum() {
            return this.minimum;
        }

        public float getLook(@NotNull MarkdownLook look) {
            return (look == MarkdownLook.PIXEL) ? this.pixelValue : (look == MarkdownLook.NEUTRAL) ? this.neutralValue : this.classicValue;
        }

        @Override
        public @NotNull Type getType() {
            return Type.FLOAT;
        }

        @Override
        public Float getValue() {
            return this.value;
        }

        @Override
        public void setValue(Float value) {
            this.set(value);
        }

        @Override
        public Float getLookValue(@NotNull MarkdownLook look) {
            return this.getLook(look);
        }

    }

    public static final class EnumOption<E extends Enum<E>> extends MarkdownStyleOption<E> {

        private final E classicValue;
        private final E pixelValue;
        private final E neutralValue;
        @NotNull
        private E value;

        EnumOption(@NotNull MarkdownStyle style, @NotNull String key, @NotNull Group group, @NotNull Impact impact, @NotNull E classicValue, @NotNull E pixelValue, @NotNull E neutralValue) {
            super(style, key, group, impact);
            this.classicValue = classicValue;
            this.pixelValue = pixelValue;
            this.neutralValue = neutralValue;
            this.value = classicValue;
        }

        @NotNull
        public E get() {
            return this.value;
        }

        public void set(@NotNull E value) {
            if (this.value == Objects.requireNonNull(value)) return;
            this.value = value;
            this.changed();
        }

        /**
         * Returns all values the option can have.
         */
        @NotNull
        public E[] getValues() {
            return this.classicValue.getDeclaringClass().getEnumConstants();
        }

        @Override
        public @NotNull Type getType() {
            return Type.ENUM;
        }

        @Override
        public E getValue() {
            return this.value;
        }

        @Override
        public void setValue(E value) {
            this.set(value);
        }

        @Override
        public E getLookValue(@NotNull MarkdownLook look) {
            return (look == MarkdownLook.PIXEL) ? this.pixelValue : (look == MarkdownLook.NEUTRAL) ? this.neutralValue : this.classicValue;
        }

    }

    /**
     * A color. It either is fixed or follows something that can change, like the theme:
     * <ul>
     *     <li>{@link #set(DrawableColor)} gives it a fixed color.</li>
     *     <li>{@link #follow(IntSupplier)} lets it follow something. The renderer asks for the new color at the start of every frame, so the option can still return the old one before that.</li>
     * </ul>
     * Applying a look replaces both.<br><br>
     *
     * {@linkplain #isOptional() Optional} colors can also be unset. Then text keeps the color it has without the option, and other things, like frames and backgrounds, don't get drawn.
     */
    public static final class ColorOption extends MarkdownStyleOption<DrawableColor> {

        private final LookColor classicValue;
        private final LookColor pixelValue;
        private final LookColor neutralValue;
        private final boolean optional;
        /** The source the color follows. NULL if the color is fixed or unset. */
        @Nullable
        private IntSupplier source;
        private boolean set;
        private int argb;
        /** The color as an object, built when it gets asked for. */
        @Nullable
        private DrawableColor color;

        ColorOption(@NotNull MarkdownStyle style, @NotNull String key, @NotNull Group group, @NotNull Impact impact, boolean optional, @NotNull LookColor classicValue, @NotNull LookColor pixelValue, @NotNull LookColor neutralValue) {
            super(style, key, group, impact);
            this.optional = optional;
            this.classicValue = classicValue;
            this.pixelValue = pixelValue;
            this.neutralValue = neutralValue;
            if (!optional && (!classicValue.set || !pixelValue.set || !neutralValue.set)) throw new IllegalArgumentException("Only optional colors can be unset: " + key);
            this.source = classicValue.source;
            this.set = classicValue.set;
            this.argb = (classicValue.source != null) ? classicValue.source.getAsInt() : classicValue.argb;
        }

        /**
         * Returns if the option has a color. Only {@linkplain #isOptional() optional} colors can have none.
         */
        public boolean isSet() {
            return this.set;
        }

        /**
         * Returns if the option can be unset.
         */
        public boolean isOptional() {
            return this.optional;
        }

        /**
         * Returns if the color follows a source that can change, like the theme.
         */
        public boolean isFollowing() {
            return this.source != null;
        }

        /**
         * Returns the color as ARGB value, or 0 if the option is unset.
         */
        public int argb() {
            return this.argb;
        }

        /**
         * Returns the color, or NULL if the option is unset.
         */
        @Nullable
        public DrawableColor get() {
            if (!this.set) return null;
            if (this.color == null) this.color = new DrawableColor(this.argb);
            return this.color;
        }

        /**
         * Gives the option a fixed color, so it doesn't follow anything anymore.
         *
         * @param color NULL unsets the color, which only works if it is {@linkplain #isOptional() optional}.
         * @throws NullPointerException If the color is NULL, but not optional.
         */
        public void set(@Nullable DrawableColor color) {
            if ((color == null) && !this.optional) throw new NullPointerException("The color is not optional: " + this.getKey());
            this.source = null;
            this.update(color != null, (color != null) ? color.argb() : 0);
            // The given object stays the one the option returns
            this.color = color;
        }

        /**
         * Lets the color follow something that can change from now on, until {@link #set(DrawableColor)} or a look gives it another color.
         *
         * @param source Returns the current color as ARGB value. The renderer calls it at the start of every frame, so it has to be fast.
         */
        public void follow(@NotNull IntSupplier source) {
            this.source = Objects.requireNonNull(source);
            this.update(true, source.getAsInt());
        }

        /**
         * Reads the source of the color again.
         *
         * @return If that changed the color.
         */
        boolean updateFollowedColor() {
            if (this.source == null) return false;
            int argb = this.source.getAsInt();
            if (this.argb == argb) return false;
            this.argb = argb;
            this.color = null;
            return true;
        }

        private void update(boolean set, int argb) {
            boolean changed = (this.set != set) || (this.argb != argb);
            this.set = set;
            this.argb = argb;
            this.color = null;
            if (changed) this.changed();
        }

        private void apply(@NotNull LookColor look) {
            if (look.source != null) {
                this.follow(look.source);
            } else {
                this.set(look.set ? look.resolve() : null);
            }
        }

        @NotNull
        private LookColor lookColor(@NotNull MarkdownLook look) {
            return (look == MarkdownLook.PIXEL) ? this.pixelValue : (look == MarkdownLook.NEUTRAL) ? this.neutralValue : this.classicValue;
        }

        @Override
        public void applyLook(@NotNull MarkdownLook look) {
            this.apply(this.lookColor(look));
        }

        @Override
        public @NotNull Type getType() {
            return Type.COLOR;
        }

        @Override
        @Nullable
        public DrawableColor getValue() {
            return this.get();
        }

        @Override
        public void setValue(@Nullable DrawableColor value) {
            this.set(value);
        }

        @Override
        @Nullable
        public DrawableColor getLookValue(@NotNull MarkdownLook look) {
            LookColor lookColor = this.lookColor(look);
            return lookColor.set ? lookColor.resolve() : null;
        }

    }

    /**
     * The identifier of a font that Minecraft or a resource pack has, like "minecraft:uniform". Smooth fonts don't work here. NULL means that there is no special font, so the text has the same one
     * as the text around it.
     */
    public static final class FontOption extends MarkdownStyleOption<Identifier> {

        @Nullable
        private final Identifier classicValue;
        @Nullable
        private final Identifier pixelValue;
        @Nullable
        private final Identifier neutralValue;
        @Nullable
        private Identifier value;

        FontOption(@NotNull MarkdownStyle style, @NotNull String key, @NotNull Group group, @NotNull Impact impact, @Nullable Identifier classicValue, @Nullable Identifier pixelValue, @Nullable Identifier neutralValue) {
            super(style, key, group, impact);
            this.classicValue = classicValue;
            this.pixelValue = pixelValue;
            this.neutralValue = neutralValue;
            this.value = classicValue;
        }

        public boolean isSet() {
            return this.value != null;
        }

        @Nullable
        public Identifier get() {
            return this.value;
        }

        public void set(@Nullable Identifier value) {
            if (Objects.equals(this.value, value)) return;
            this.value = value;
            this.changed();
        }

        @Override
        public @NotNull Type getType() {
            return Type.FONT;
        }

        @Override
        @Nullable
        public Identifier getValue() {
            return this.value;
        }

        @Override
        public void setValue(@Nullable Identifier value) {
            this.set(value);
        }

        @Override
        @Nullable
        public Identifier getLookValue(@NotNull MarkdownLook look) {
            return (look == MarkdownLook.PIXEL) ? this.pixelValue : (look == MarkdownLook.NEUTRAL) ? this.neutralValue : this.classicValue;
        }

    }

    /**
     * The color a look gives a {@link ColorOption}: no color, a fixed color, or a source the color follows.
     */
    static final class LookColor {

        static final LookColor NONE = new LookColor(false, 0, null);

        private final boolean set;
        private final int argb;
        @Nullable
        private final IntSupplier source;

        private LookColor(boolean set, int argb, @Nullable IntSupplier source) {
            this.set = set;
            this.argb = argb;
            this.source = source;
        }

        @NotNull
        static LookColor of(int argb) {
            return new LookColor(true, argb, null);
        }

        @NotNull
        static LookColor following(@NotNull IntSupplier source) {
            return new LookColor(true, 0, source);
        }

        @NotNull
        private DrawableColor resolve() {
            return new DrawableColor((this.source != null) ? this.source.getAsInt() : this.argb);
        }

    }

}
