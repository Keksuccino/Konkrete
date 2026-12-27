package de.keksuccino.persephone.config.gui;

import de.keksuccino.persephone.config.ConfigValue;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Slider widget used by {@link ConfigScreen}. Its {@link SliderRange} snaps mouse and keyboard input
 * to explicit steps before a value is stored, so the visual handle and config can never diverge.
 */
public class ConfigSlider<T> extends AbstractSliderButton {

    protected final ConfigValue<T> option;
    protected final SliderRange<T> range;
    protected final Function<T, Component> messageFactory;
    protected final BiConsumer<ConfigSlider<T>, T> valueChanged;
    protected final Runnable controlsChanged;

    /**
     * @param valueChanged Gets called after a changed value is stored.
     * @param controlsChanged Gets called after every movement. In a {@link ConfigScreen}, this has to be {@link ConfigScreen#updateOptionResetButtons()}.
     */
    public ConfigSlider(@NotNull ConfigValue<T> option, @NotNull SliderRange<T> range, @NotNull Function<T, Component> messageFactory, @NotNull BiConsumer<ConfigSlider<T>, T> valueChanged, @NotNull Runnable controlsChanged, int width) {
        super(0, 0, width, DEFAULT_HEIGHT, CommonComponents.EMPTY, range.toSliderValue(option.getValue(), option.getDefaultValue()));
        this.option = Objects.requireNonNull(option);
        this.range = Objects.requireNonNull(range);
        this.messageFactory = Objects.requireNonNull(messageFactory);
        this.valueChanged = Objects.requireNonNull(valueChanged);
        this.controlsChanged = Objects.requireNonNull(controlsChanged);
        this.updateMessage();
    }

    @Override
    protected void updateMessage() {
        this.setMessage(this.messageFactory.apply(this.getSelectedValue()));
    }

    @Override
    protected void setValue(double newValue) {
        T snappedValue = this.range.fromSliderValue(newValue, this.option.getDefaultValue());
        super.setValue(this.range.toSliderValue(snappedValue, this.option.getDefaultValue()));
    }

    @Override
    protected void applyValue() {
        T selectedValue = this.getSelectedValue();
        if (!Objects.equals(this.option.getValue(), selectedValue)) {
            this.option.setValue(selectedValue);
            if (Objects.equals(this.option.getValue(), selectedValue)) {
                this.valueChanged.accept(this, selectedValue);
            } else {
                // ConfigValue rolls back failed writes. Keep the slider handle aligned with the restored value.
                this.refreshFromOption();
            }
        }
        this.controlsChanged.run();
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        if (!this.canChangeValue || !event.isLeft() && !event.isRight()) return super.keyPressed(event);
        double sliderStep = 1.0D / this.range.stepCount();
        this.setValue(this.value + (event.isLeft() ? -sliderStep : sliderStep));
        return true;
    }

    /** Moves the handle to the current config value, for example after it got reset. */
    public void refreshFromOption() {
        this.value = this.range.toSliderValue(this.option.getValue(), this.option.getDefaultValue());
        this.updateMessage();
    }

    /** The value at the current handle position. */
    @NotNull
    public T getSelectedValue() {
        return this.range.fromSliderValue(this.value, this.option.getDefaultValue());
    }

    /**
     * Converts between config values and handle positions, which go from 0.0 to 1.0. Implement this for
     * value types and scales that {@link #integers} and {@link #floats} don't cover.
     */
    public interface SliderRange<T> {

        /** A whole-number range. It must divide evenly by the step. */
        @NotNull
        static SliderRange<Integer> integers(int minimum, int maximum, int step) {
            return new IntegerSliderRange(minimum, maximum, step);
        }

        /** A stepped float range. It must divide evenly by the step. */
        @NotNull
        static SliderRange<Float> floats(float minimum, float maximum, float step) {
            return new FloatSliderRange(minimum, maximum, step);
        }

        /** How many steps the range has, at least one. The arrow keys move the handle by one step. */
        int stepCount();

        /** @param fallback The default value of the option, for values that have no handle position. */
        double toSliderValue(@NotNull T value, @NotNull T fallback);

        /**
         * Gets the value of the step that is closest to the handle position.
         *
         * @param sliderValue Can be out of range or not finite.
         * @param fallback The default value of the option, for positions that have no value.
         */
        @NotNull
        T fromSliderValue(double sliderValue, @NotNull T fallback);

    }

    private record IntegerSliderRange(int minimum, int maximum, int step) implements SliderRange<Integer> {

        private IntegerSliderRange {
            if (step <= 0) throw new IllegalArgumentException("Integer slider step must be greater than zero.");
            if (minimum >= maximum) throw new IllegalArgumentException("Integer slider maximum must be greater than its minimum.");
            long span = (long) maximum - minimum;
            if (span % step != 0L) throw new IllegalArgumentException("Integer slider range must divide evenly by its step.");
            if (span / step > Integer.MAX_VALUE) throw new IllegalArgumentException("Integer slider range contains too many steps.");
        }

        @Override
        public int stepCount() {
            return (int) (((long) this.maximum - this.minimum) / this.step);
        }

        @Override
        public double toSliderValue(@NotNull Integer value, @NotNull Integer fallback) {
            int normalizedValue = this.normalize(value);
            return ((long) normalizedValue - this.minimum) / (double) ((long) this.maximum - this.minimum);
        }

        @NotNull
        @Override
        public Integer fromSliderValue(double sliderValue, @NotNull Integer fallback) {
            double safeSliderValue = Double.isFinite(sliderValue) ? sliderValue : this.toSliderValue(fallback, fallback);
            int stepIndex = (int) Math.round(Math.max(0.0D, Math.min(1.0D, safeSliderValue)) * this.stepCount());
            return (int) ((long) this.minimum + (long) stepIndex * this.step);
        }

        private int normalize(int value) {
            int clampedValue = Math.max(this.minimum, Math.min(this.maximum, value));
            int stepIndex = (int) Math.round(((long) clampedValue - this.minimum) / (double) this.step);
            return (int) ((long) this.minimum + (long) stepIndex * this.step);
        }

    }

    private record FloatSliderRange(float minimum, float maximum, float step, int stepCount) implements SliderRange<Float> {

        private FloatSliderRange(float minimum, float maximum, float step) {
            this(minimum, maximum, step, calculateStepCount(minimum, maximum, step));
        }

        private FloatSliderRange {
            if (!Float.isFinite(minimum) || !Float.isFinite(maximum) || !Float.isFinite(step)) throw new IllegalArgumentException("Float slider range values must be finite.");
            if (minimum >= maximum) throw new IllegalArgumentException("Float slider maximum must be greater than its minimum.");
            if (step <= 0.0F) throw new IllegalArgumentException("Float slider step must be greater than zero.");
        }

        @Override
        public double toSliderValue(@NotNull Float value, @NotNull Float fallback) {
            float normalizedValue = this.normalize(value, fallback);
            return ((double) normalizedValue - this.minimum) / ((double) this.maximum - this.minimum);
        }

        @NotNull
        @Override
        public Float fromSliderValue(double sliderValue, @NotNull Float fallback) {
            double safeSliderValue = Double.isFinite(sliderValue) ? sliderValue : this.toSliderValue(fallback, fallback);
            int stepIndex = (int) Math.round(Math.max(0.0D, Math.min(1.0D, safeSliderValue)) * this.stepCount);
            return this.valueAt(stepIndex);
        }

        private float normalize(float value, float fallback) {
            float safeFallback = Float.isFinite(fallback) ? fallback : this.minimum;
            float safeValue = Float.isFinite(value) ? value : safeFallback;
            double sliderValue = ((double) Math.max(this.minimum, Math.min(this.maximum, safeValue)) - this.minimum) / ((double) this.maximum - this.minimum);
            return this.valueAt((int) Math.round(sliderValue * this.stepCount));
        }

        private float valueAt(int stepIndex) {
            return (float) (this.minimum + stepIndex * ((double) this.maximum - this.minimum) / this.stepCount);
        }

        private static int calculateStepCount(float minimum, float maximum, float step) {
            if (!Float.isFinite(minimum) || !Float.isFinite(maximum) || !Float.isFinite(step) || minimum >= maximum || step <= 0.0F) return 0;
            double rawStepCount = ((double) maximum - minimum) / step;
            long roundedStepCount = Math.round(rawStepCount);
            if (roundedStepCount <= 0L || roundedStepCount > Integer.MAX_VALUE || Math.abs(rawStepCount - roundedStepCount) > 0.00001D * Math.max(1.0D, rawStepCount)) {
                throw new IllegalArgumentException("Float slider range must divide evenly by its step.");
            }
            return (int) roundedStepCount;
        }

    }

}
