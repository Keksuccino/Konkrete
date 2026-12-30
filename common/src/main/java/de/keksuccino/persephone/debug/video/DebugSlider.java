package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.config.gui.ConfigSlider.SliderRange;
import de.keksuccino.persephone.config.options.NumberRange;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * A normal slider for a number that doesn't belong to a config.
 */
final class DebugSlider extends AbstractSliderButton {

    private final SliderRange<Double> range;
    private final DoubleFunction<Component> label;
    private final DoubleConsumer changed;

    /**
     * @param range Needs steps.
     * @param label Gets the value and returns the complete text of the slider.
     * @param changed Gets called with every new value that the user chooses.
     */
    DebugSlider(int width, @NotNull NumberRange<Double> range, double value, @NotNull DoubleFunction<Component> label, @NotNull DoubleConsumer changed) {
        super(0, 0, width, DEFAULT_HEIGHT, CommonComponents.EMPTY, 0.0D);
        this.range = SliderRange.of(range);
        this.label = label;
        this.changed = changed;
        this.value = this.range.toSliderValue(value, value);
        this.updateMessage();
    }

    private double getSelectedValue() {
        return this.range.fromSliderValue(this.value, 0.0D);
    }

    @Override
    protected void setValue(double newValue) {
        // Moves the handle to the closest step
        super.setValue(this.range.toSliderValue(this.range.fromSliderValue(newValue, 0.0D), 0.0D));
    }

    @Override
    protected void updateMessage() {
        this.setMessage(this.label.apply(this.getSelectedValue()));
    }

    @Override
    protected void applyValue() {
        this.changed.accept(this.getSelectedValue());
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        if (!this.canChangeValue || (!event.isLeft() && !event.isRight())) return super.keyPressed(event);
        double step = 1.0D / this.range.stepCount();
        this.setValue(this.value + (event.isLeft() ? -step : step));
        return true;
    }

}
