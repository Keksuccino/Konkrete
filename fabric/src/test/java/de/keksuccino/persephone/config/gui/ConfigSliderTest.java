package de.keksuccino.persephone.config.gui;

import de.keksuccino.persephone.config.gui.ConfigSlider.SliderRange;
import de.keksuccino.persephone.config.options.ModOptions;
import de.keksuccino.persephone.config.options.NumberRange;
import de.keksuccino.persephone.config.options.Option;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ConfigSliderTest {

    @Test
    void integerRangeUsesTheCompleteRangeAndConfiguredSteps() {
        assertEquals(1, SliderRange.integers(1, 401, 4).fromSliderValue(-1.0D, 101));
        assertEquals(5, SliderRange.integers(1, 401, 4).fromSliderValue(0.01D, 101));
        assertEquals(101, SliderRange.integers(1, 401, 4).fromSliderValue(0.25D, 101));
        assertEquals(401, SliderRange.integers(1, 401, 4).fromSliderValue(2.0D, 101));
        assertEquals(101, SliderRange.integers(1, 401, 4).fromSliderValue(Double.NaN, 101));
    }

    @Test
    void integerRangeNormalizesStoredAndContinuousValues() {
        assertEquals(0.0D, SliderRange.integers(1, 401, 4).toSliderValue(-10, 101));
        assertEquals(0.25D, SliderRange.integers(1, 401, 4).toSliderValue(102, 101));
        assertEquals(1.0D, SliderRange.integers(1, 401, 4).toSliderValue(900, 101));
        assertEquals(0.01D, snap(SliderRange.integers(1, 401, 4), 0.014D, 101));
        assertEquals(0.02D, snap(SliderRange.integers(1, 401, 4), 0.015D, 101));
        assertEquals(Integer.MAX_VALUE, SliderRange.integers(Integer.MIN_VALUE, Integer.MAX_VALUE, 3).fromSliderValue(1.0D, 0));
    }

    @Test
    void integerRangeRejectsInvalidDefinitions() {
        assertThrows(IllegalArgumentException.class, () -> SliderRange.integers(0, 10, 0));
        assertThrows(IllegalArgumentException.class, () -> SliderRange.integers(10, 10, 1));
        assertThrows(IllegalArgumentException.class, () -> SliderRange.integers(0, 10, 3));
        assertThrows(IllegalArgumentException.class, () -> SliderRange.integers(Integer.MIN_VALUE, Integer.MAX_VALUE, 1));
    }

    @Test
    void floatRangeUsesTheCompleteRangeInConfiguredSteps() {
        assertEquals(0.0F, SliderRange.floats(0.0F, 5.0F, 0.05F).fromSliderValue(-1.0D, 0.3F));
        assertEquals(0.05F, SliderRange.floats(0.0F, 5.0F, 0.05F).fromSliderValue(0.01D, 0.3F));
        assertEquals(0.45F, SliderRange.floats(0.0F, 5.0F, 0.05F).fromSliderValue(0.09D, 0.3F));
        assertEquals(5.0F, SliderRange.floats(0.0F, 5.0F, 0.05F).fromSliderValue(2.0D, 0.3F));
        assertEquals(0.3F, SliderRange.floats(0.0F, 5.0F, 0.05F).fromSliderValue(Double.NaN, 0.3F));
    }

    @Test
    void floatRangeNormalizesStoredAndContinuousValues() {
        assertEquals(0.09D, SliderRange.floats(0.0F, 5.0F, 0.05F).toSliderValue(0.45F, 0.3F), 0.00000001D);
        assertEquals(0.06D, SliderRange.floats(0.0F, 5.0F, 0.05F).toSliderValue(Float.NaN, 0.3F), 0.00000001D);
        assertEquals(0.01D, snap(SliderRange.floats(0.0F, 5.0F, 0.05F), 0.014D, 0.3F), 0.00000001D);
        assertEquals(0.02D, snap(SliderRange.floats(0.0F, 5.0F, 0.05F), 0.015D, 0.3F), 0.00000001D);
    }

    @Test
    void floatRangeRejectsInvalidDefinitions() {
        assertThrows(IllegalArgumentException.class, () -> SliderRange.floats(0.0F, 1.0F, 0.3F));
        assertThrows(IllegalArgumentException.class, () -> SliderRange.floats(Float.NaN, 1.0F, 0.1F));
        assertThrows(IllegalArgumentException.class, () -> SliderRange.floats(0.0F, Float.MAX_VALUE, Float.MIN_VALUE));
    }

    @Test
    void rangeOfAnOptionNeedsSteps() {
        assertEquals(0.3D, SliderRange.of(new NumberRange<>(0.1D, 1.0D, 0.1D)).fromSliderValue(2.0D / 9.0D, 0.3D));
        assertThrows(IllegalArgumentException.class, () -> SliderRange.of(new NumberRange<>(0, 10)));
    }

    @Test
    void theSliderOnlyShowsAndTellsWhatTheOptionHas(@TempDir Path directory) {
        Option<Integer> option = new ModOptions(directory.resolve("config.json")) { }.define("value", 50).range(10, 100).create();
        List<Integer> calls = new ArrayList<>();
        ConfigSlider<Integer> slider = new ConfigSlider<>(option, SliderRange.integers(0, 100, 1), value -> Component.empty(), (changedSlider, value) -> calls.add(value), () -> { }, 100);

        for (double handle : new double[]{0.8D, 0.8D, 0.0D, 0.0D}) slider.setValue(handle);

        assertEquals(List.of(80, 10), calls);
        assertEquals(10, slider.getSelectedValue());
    }

    private static <T> double snap(SliderRange<T> range, double sliderValue, T fallback) {
        return range.toSliderValue(range.fromSliderValue(sliderValue, fallback), fallback);
    }

}
