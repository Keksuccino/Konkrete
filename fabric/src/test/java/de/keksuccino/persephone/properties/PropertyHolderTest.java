package de.keksuccino.persephone.properties;

import de.keksuccino.persephone.properties.types.BooleanProperty;
import de.keksuccino.persephone.properties.types.IntegerProperty;
import de.keksuccino.persephone.properties.types.StringProperty;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PropertyHolderTest {

    @Test
    void savesAndLoadsAllPropertiesInOrder() {
        PropertyHolder holder = newHolder();
        holder.getProperty("size", IntegerProperty.class).set(5);
        holder.getProperty("name", StringProperty.class).set("Steve");
        PropertyContainer container = new PropertyContainer("box");
        holder.serializeProperties(container);
        assertEquals(List.of("size", "name", "visible"), List.copyOf(container.getProperties().keySet()));

        PropertyHolder loaded = newHolder();
        loaded.deserializeProperties(container);
        assertEquals("[size=5, name=Steve, visible=true]", loaded.getProperties().toString());
        loaded.resetProperties();
        assertTrue(loaded.getProperties().stream().allMatch(Property::isDefault));
    }

    @Test
    void copiesOnlyMatchingProperties() {
        PropertyHolder source = newHolder();
        source.getProperty("size", IntegerProperty.class).setManualInput("{\"placeholder\":\"size\"}");
        source.putProperty(new StringProperty("visible", "yes")).set("no");
        source.putProperty(new StringProperty("other", ""));
        PropertyHolder target = newHolder();
        target.getProperty("name", StringProperty.class).set("Alex");

        target.copyPropertyValuesFrom(source, property -> !property.isDefault());

        assertEquals("[size={\"placeholder\":\"size\"}, name=Alex, visible=true]", target.getProperties().toString());
    }

    @Test
    void findsPropertiesByType() {
        PropertyHolder holder = newHolder();
        assertNotNull(holder.getProperty("size", IntegerProperty.class));
        assertNull(holder.getProperty("size", StringProperty.class));
        assertNull(holder.getProperty("missing", StringProperty.class));
        holder.removeProperty("size");
        assertNull(holder.getProperty("size"));
    }

    private static PropertyHolder newHolder() {
        PropertyHolder holder = PropertyHolder.create();
        holder.putProperty(new IntegerProperty("size", 1));
        holder.putProperty(new StringProperty("name", "nobody"));
        holder.putProperty(new BooleanProperty("visible", true));
        return holder;
    }

}
