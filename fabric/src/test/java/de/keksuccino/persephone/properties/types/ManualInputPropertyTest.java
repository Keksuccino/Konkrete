package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.PropertyCodec;
import de.keksuccino.persephone.properties.PropertyContainer;
import de.keksuccino.persephone.properties.PropertySnapshot;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ManualInputPropertyTest {

    @Test
    void theTextWinsAsLongAsItIsAValidValue() {
        String[] placeholder = {"250"};
        IntegerProperty property = new IntegerProperty("size", 100);
        property.setTextResolver(text -> text.replace("{size}", placeholder[0]));
        property.setManualInput("{size}");
        assertEquals(250, property.getInteger());
        placeholder[0] = "300.9";
        assertEquals(300, property.getInteger(), "calculated numbers often have decimals");
        for (String invalid : List.of("", "big", "NaN", "Infinity")) {
            placeholder[0] = invalid;
            assertEquals(100, property.getInteger(), invalid);
        }
        assertEquals("{size}", property.getInputText());
        assertEquals("Infinity", property.getAsString());
        assertFalse(property.isDefault());
    }

    @Test
    void allTypesReadText() {
        LongProperty longProperty = new LongProperty("a", 1L);
        assertEquals(500L, longProperty.setManualInput("500.0").get());
        assertEquals(Long.MAX_VALUE, longProperty.setManualInput("9223372036854775807").get());
        FloatProperty floatProperty = new FloatProperty("a", 1.0F);
        assertEquals(0.5F, floatProperty.setManualInput(".5").get());
        assertEquals(1.0F, floatProperty.setManualInput("NaN").get());
        assertEquals(0.25D, new DoubleProperty("a", 1.0D).setManualInput("0.25").get());
        assertEquals(true, new BooleanProperty("a", false).setManualInput(" TRUE ").get());
    }

    @Test
    void loadsNumbersAndTextLikeTheyGotSaved() {
        assertLoads(new IntegerProperty("a", 1), "-5", "-5", -5);
        assertLoads(new IntegerProperty("a", 1), "5.7", "5.7", 5);
        assertLoads(new IntegerProperty("a", 1), " 5", " 5", 5);
        assertLoads(new IntegerProperty("a", 1), "{\"placeholder\":\"unknown\"}", "{\"placeholder\":\"unknown\"}", 1);
        assertLoads(new IntegerProperty("a", 1), "", "", 1);
        assertLoads(new FloatProperty("a", 1.0F), "5", "5.0", 5.0F);
        assertLoads(new FloatProperty("a", 1.0F), "NaN", "NaN", Float.NaN);
        assertLoads(new DoubleProperty("a", 1.0D), "1e3", "1000.0", 1000.0D);
        assertLoads(new LongProperty("a", 1L), "99999999999", "99999999999", 99999999999L);
        assertLoads(new BooleanProperty("a", true), "False ", "false", false);
        assertLoads(new BooleanProperty("a", true), "no", "no", true);
    }

    private static <T> void assertLoads(ManualInputProperty<T> property, String saved, String savedAgain, T value) {
        property.setTextResolver(null);
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("a", saved);
        property.set(null).deserialize(container).serialize(container);
        assertEquals(value, property.get(), saved);
        assertEquals(savedAgain, container.getValue("a"), saved);
    }

    @Test
    void settingAValueRemovesTheText() {
        IntegerProperty property = new IntegerProperty("size", 1);
        property.setManualInput("5").setUnchecked(2);
        assertFalse(property.hasManualInput());
        assertEquals(2, property.getInteger());
        property.setManualInput("5").setManualInput("");
        assertNull(property.getManualInput());
        assertEquals(2, property.getInteger(), "the value from before the text comes back");
        assertTrue(property.setManualInput("5").resetToDefault().isDefault());
    }

    @Test
    void snapshotsKeepValueAndText() {
        FloatProperty property = new FloatProperty("size", 1.0F);
        property.setSetProcessor(value -> Math.min(value, 10.0F));
        property.set(3.0F);
        property.setManualInput("{x}");
        PropertySnapshot<Float> snapshot = property.createSnapshot();
        assertEquals(new PropertySnapshot<>(3.0F, "{x}"), snapshot);

        FloatProperty other = new FloatProperty("size", 1.0F);
        other.copyValueFrom(property);
        assertEquals(snapshot, other.createSnapshot());
        property.applySnapshot(new PropertySnapshot<>(50.0F, null));
        assertEquals(50.0F, property.getFloat());
        assertEquals("{x}", other.getManualInput());
    }

    @Test
    void listenersGetTheValuesTheTextStandsFor() {
        IntegerProperty property = new IntegerProperty("size", 1);
        List<String> events = new ArrayList<>();
        property.addListener((oldValue, newValue) -> events.add(oldValue + ">" + newValue));
        property.setManualInput("5").setManualInput("text").set(2);
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("size", "7.5");
        property.deserialize(container);
        assertEquals(List.of("1>5", "5>1", "1>2", "2>7"), events);
    }

    @Test
    void textOnlyGetsParsedWhenItChanged() {
        List<String> parsed = new ArrayList<>();
        String[] placeholder = {"a"};
        ManualInputProperty<String> property = new ManualInputProperty<>("name", "default", PropertyCodec.STRING) {

            @Override
            protected String parseInput(String text) {
                parsed.add(text);
                return text;
            }

        };
        property.setTextResolver(text -> placeholder[0]);
        property.setManualInput("{x}");
        assertEquals("a", property.get());
        assertEquals("a", property.get());
        placeholder[0] = "b";
        assertEquals("b", property.get());
        assertEquals(List.of("a", "b"), parsed);
    }

}
