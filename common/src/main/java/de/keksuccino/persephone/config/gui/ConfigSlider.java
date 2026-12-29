package de.keksuccino.persephone.config.gui;

import de.keksuccino.persephone.config.ConfigValue;
import de.keksuccino.persephone.config.options.NumberRange;
import de.keksuccino.persephone.math.MathUtils;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * A slider that changes a {@link ConfigValue} and saves every step right away. {@link ConfigScreen#addSliderOption} and the other slider methods of {@link ConfigScreen} create one and add it to the
 * screen.
 *
 * <p>Players can only select the steps of its {@link SliderRange}. If the value is between two steps or outside of the range, for example because someone edited the file, the slider shows the closest
 * step. The config keeps its own value until the player moves the slider.</p>
 */
public class ConfigSlider<T> extends AbstractSliderButton {

    protected final ConfigValue<T> option;
    protected final SliderRange<T> range;
    protected final Function<T, Component> messageFactory;
    protected final BiConsumer<ConfigSlider<T>, T> valueChanged;
    protected final Runnable controlsChanged;

    /**
     * @param option Needs a default value.
     * @param messageFactory Gets the value and returns the complete text of the slider, so with the name of the option.
     * @param valueChanged Gets called after the player changed the value and it got saved, but not by {@link #refreshFromOption()}.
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
        T previousValue = this.option.getValue();
        if (!Objects.equals(previousValue, selectedValue)) {
            this.option.setValue(selectedValue);
            T newValue = this.option.getValue();
            // The config takes back changes that it can't write into the file, and options can have limits. The handle must never claim a value that the option doesn't have.
            if (!Objects.equals(newValue, selectedValue)) this.refreshFromOption();
            if (!Objects.equals(newValue, previousValue)) this.valueChanged.accept(this, newValue);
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
     * value types and scales that {@link #of} doesn't cover.
     */
    public interface SliderRange<T> {

        /** A range of numbers. It must have steps, otherwise this throws an {@link IllegalArgumentException}. */
        @NotNull
        static <T extends Number> SliderRange<T> of(@NotNull NumberRange<T> range) {
            return new NumberSliderRange<>(range);
        }

        /** A whole-number range. It must divide evenly by the step. */
        @NotNull
        static SliderRange<Integer> integers(int minimum, int maximum, int step) {
            return of(new NumberRange<>(minimum, maximum, step));
        }

        /** A stepped float range. It must divide evenly by the step. */
        @NotNull
        static SliderRange<Float> floats(float minimum, float maximum, float step) {
            return of(new NumberRange<>(minimum, maximum, step));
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

    private record NumberSliderRange<T extends Number>(@NotNull NumberRange<T> range) implements SliderRange<T> {

        private NumberSliderRange {
            if (!range.hasSteps()) throw new IllegalArgumentException("The range of a slider needs steps.");
        }

        @Override
        public int stepCount() {
            return this.range.getStepCount();
        }

        @Override
        public double toSliderValue(@NotNull T value, @NotNull T fallback) {
            return this.range.getClosestStep(Double.isFinite(value.doubleValue()) ? value : fallback) / (double) this.stepCount();
        }

        @NotNull
        @Override
        public T fromSliderValue(double sliderValue, @NotNull T fallback) {
            double safeSliderValue = Double.isFinite(sliderValue) ? MathUtils.clamp01(sliderValue) : this.toSliderValue(fallback, fallback);
            return this.range.getStepValue((int) Math.round(safeSliderValue * this.stepCount()));
        }

    }

}
