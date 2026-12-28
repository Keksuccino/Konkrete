package de.keksuccino.persephone.properties;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PropertyContainerTest {

    @Test
    void valuesAlreadyLookLikeTheyDoAfterLoading() {
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("lines", "1\r\n2\r3%%!serialized_property_newline!%%4");
        container.putProperty("number", 5);
        assertEquals("1\n2\n3\n4", container.getValue("lines"));
        assertEquals(Map.of("lines", "1\n2\n3\n4", "number", "5"), container.getProperties());
        assertEquals("fallback", container.getValue("missing", "fallback"));
    }

    @Test
    void nullRemovesProperties() {
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("a", "1");
        container.putProperty("a", null);
        container.putProperty("b", null);
        assertFalse(container.hasProperty("a"));
        assertNull(container.getValue("b"));
    }

    @Test
    void protectedContainersNeverLoseValues() {
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("a", "1");
        container.setOverwriteProtected(true);
        PropertyContainer other = new PropertyContainer("other");
        other.putProperty("b", "2");
        other.putProperty("a", "2");

        assertThrows(IllegalStateException.class, () -> container.putProperty("a", "2"));
        assertThrows(IllegalStateException.class, () -> container.putProperty("a", null));
        assertThrows(IllegalStateException.class, () -> container.putAll(other));
        assertEquals(Map.of("a", "1"), container.getProperties());

        container.setOverwriteProtected(false);
        container.putAll(other);
        assertEquals(List.of("a", "b"), List.copyOf(container.getProperties().keySet()));
        assertEquals("2", container.getValue("a"));
        assertEquals("box", container.getType());
    }

    @Test
    void typedPropertiesCantGetAddedAsValue() {
        PropertyContainer container = new PropertyContainer("box");
        assertThrows(IllegalArgumentException.class, () -> container.putProperty("a", new Property<>("a", "1", PropertyCodec.STRING)));
    }

}
