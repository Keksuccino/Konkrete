package de.keksuccino.persephone.cycle;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringRepresentable;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ValueCycleTest {

    @Test
    void goesThroughTheValuesInBothDirections() {
        List<String> changes = new ArrayList<>();
        ValueCycle<String> cycle = ValueCycle.of(List.of("a", "b", "c")).onChange(changes::add);
        assertEquals("a", cycle.getSelected());
        assertEquals("b", cycle.next());
        assertEquals("c", cycle.next());
        assertEquals("a", cycle.next());
        assertEquals("c", cycle.previous());
        assertEquals("b", cycle.previous());
        assertEquals("b", cycle.getSelected());
        assertEquals(List.of("b", "c", "a", "c", "b"), changes);
    }

    @Test
    void selectsValues() {
        List<String> changes = new ArrayList<>();
        ValueCycle<String> cycle = ValueCycle.of(List.of("a", "b", "c")).select("c").onChange(changes::add).select("b").select("unknown", true).select(null, true);
        assertEquals("b", cycle.getSelected());
        assertEquals(List.of(), changes);
        assertEquals("c", cycle.select("c", true).getSelected());
        assertEquals(List.of("c"), changes);
    }

    @Test
    void needsAValue() {
        assertThrows(IllegalArgumentException.class, () -> ValueCycle.of(List.of()));
        assertEquals("a", ValueCycle.of(List.of("a")).previous());
    }

    @Test
    void changesToTheOriginalListDoNotMatter() {
        List<String> values = new ArrayList<>(List.of("a", "b"));
        ValueCycle<String> cycle = ValueCycle.of(values);
        values.clear();
        assertEquals("b", cycle.next());
    }

    @Test
    void createsTexts() {
        assertEquals(Component.literal("5"), ValueCycle.of(List.of(5)).getLabel());
        assertEquals(CommonComponents.OPTION_OFF, ValueCycle.ofBoolean(false).getValueText());
        assertEquals(Component.translatable("key", CommonComponents.OPTION_ON), ValueCycle.ofBoolean(true).label("key").getLabel());
        ValueCycle<Mode> modes = ValueCycle.ofEnum(Mode.class).localized("mode");
        assertEquals(Component.translatable("mode", Component.translatable("mode.fast")), modes.getLabel());
        modes.next();
        assertEquals(Component.translatable("mode.pretty"), modes.getValueText());
        assertEquals(Component.translatable("shape.big_circle"), ValueCycle.ofEnum(Shape.class).localized("shape").getValueText());
    }

    @Test
    void everyValueHasItsOwnStyle() {
        ValueCycle<Boolean> cycle = ValueCycle.ofBoolean(true).valueStyle(value -> Style.EMPTY.withColor(value ? ChatFormatting.GREEN : ChatFormatting.RED));
        assertEquals(CommonComponents.OPTION_ON.copy().withStyle(ChatFormatting.GREEN), cycle.getValueText());
        cycle.next();
        assertEquals(CommonComponents.OPTION_OFF.copy().withStyle(ChatFormatting.RED), cycle.getValueText());
        // The shared components of Minecraft stay the way they are
        assertEquals(Style.EMPTY, CommonComponents.OPTION_OFF.getStyle());
    }

    private enum Mode { FAST, PRETTY }

    private enum Shape implements StringRepresentable {

        CIRCLE;

        @Override
        public String getSerializedName() {
            return "big_circle";
        }

    }

}
