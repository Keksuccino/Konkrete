package de.keksuccino.persephone.properties;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PropertyTest {

    @Test
    void processorsChangeStoredAndReturnedValues() {
        Property<Integer> property = new Property<>("size", 50, PropertyCodec.INTEGER).setSetProcessor(value -> Math.min(value, 10)).setGetProcessor(value -> value * 2);
        assertEquals(100, property.get(), "the default value was set before the processor");
        assertEquals(20, property.set(99).get());
        assertEquals("10", property.getSerializedValue());
        assertEquals(20, property.resetToDefault().get());
        assertEquals(50, property.getDefault());
        property.applySnapshot(new PropertySnapshot<>(99, null));
        assertEquals(198, property.get(), "snapshots restore exactly what was stored");
    }

    @Test
    void missingValuesUseTheDefaultValueAndThenTheFallback() {
        Property<String> property = new Property<>("name", null, PropertyCodec.STRING);
        assertNull(property.get());
        assertEquals("fallback", property.getOrElse("fallback"));
        assertThrows(NullPointerException.class, property::getOrDefault);
        property.setDefault("default");
        assertNull(property.get());
        assertEquals("default", property.getOrDefault());
        assertEquals("default", property.getOrElse("fallback"));
    }

    @Test
    void listenersSeeTheNewValueAndRunOnEverySet() {
        Property<Integer> property = new Property<>("size", 1, PropertyCodec.INTEGER);
        List<String> events = new ArrayList<>();
        PropertyListener<Object> listener = (oldValue, newValue) -> events.add(oldValue + ">" + newValue + "=" + property.get());
        property.addListener(listener);
        property.addListener((oldValue, newValue) -> property.removeListener(listener));

        property.set(2);
        assertEquals(List.of("1>2=2"), events);
        property.set(3);
        assertEquals(List.of("1>2=2"), events, "a listener removed this one while listeners were running");

        property.addListener(listener);
        property.addListener(listener);
        property.set(3);
        assertEquals(List.of("1>2=2", "3>3=3", "3>3=3"), events);
    }

    @Test
    void loadsOnlyValidValues() {
        Property<Integer> property = new Property<>("size", 1, PropertyCodec.INTEGER);
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("size", "5");
        assertEquals(5, property.deserialize(container).get());
        container.putProperty("size", "big");
        assertEquals(1, property.deserialize(container).get());
        property.set(7).deserialize(new PropertyContainer("empty"));
        assertEquals(1, property.get());
    }

    @Test
    void failingCodecsNeverChangeAnything() {
        Property<Integer> property = new Property<>("size", 1, PropertyCodec.of(Integer::valueOf, value -> { throw new IllegalStateException(); })).set(5);
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("size", "big");
        property.deserialize(container).serialize(container);
        assertEquals(5, property.get());
        assertEquals("big", container.getValue("size"));
    }

    @Test
    void nullGetsSavedAsMissingValue() {
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("name", "old");
        new Property<>("name", "default", PropertyCodec.STRING).set(null).serialize(container);
        assertFalse(container.hasProperty("name"));
    }

    @Test
    void copiesAreIndependentAndKeepTheirClass() {
        PropertyAttachment<String> attachment = PropertyAttachment.create("note");
        int[] calls = new int[1];
        Property<String> original = new Property<>("name", "default", PropertyCodec.STRING) {

            @Override
            public String getSerializedValue() {
                return "special " + this.get();
            }

        };
        original.setAttachment(attachment, "a").setLabelKey("label").setInputValidator(text -> !text.isEmpty()).setDisabled(true).addListener((oldValue, newValue) -> calls[0]++).set("value");

        Property<String> copy = original.copy();
        copy.setAttachment(attachment, "b").set("changed");

        assertEquals("special changed", copy.getSerializedValue());
        assertEquals("special value", original.getSerializedValue());
        assertEquals("a", original.getAttachment(attachment));
        assertEquals("label", copy.getLabelKey());
        assertTrue(copy.isDisabled());
        assertFalse(copy.isValidInput(""));
        assertEquals(1, calls[0], "copies don't have the listeners of the original");
    }

    @Test
    void attachmentsWithTheSameNameAreDifferent() {
        PropertyAttachment<String> first = PropertyAttachment.create("note");
        PropertyAttachment<Integer> second = PropertyAttachment.create("note");
        Property<String> property = new Property<>("name", null, PropertyCodec.STRING).setAttachment(first, "a").setAttachment(second, 2);
        assertEquals("a", property.getAttachment(first));
        assertEquals(2, property.getAttachment(second));
        assertNull(property.setAttachment(first, null).getAttachment(first));
    }

}
