package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.PropertyContainer;
import net.minecraft.sounds.SoundSource;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class CyclePropertyTest {

    @Test
    void enumsGetSavedAsLowercaseName() {
        for (Direction direction : Direction.values()) {
            CycleProperty<Direction> property = CycleProperty.ofEnum("direction", Direction.LEFT);
            property.set(direction);
            assertEquals(direction.name().toLowerCase(Locale.ROOT), property.getSerializedValue());
            assertEquals(direction, load(property, direction.name().toLowerCase(Locale.ROOT)));
            assertEquals(direction, load(property, direction.name()));
        }
    }

    @Test
    void otherValuesGetSavedAsTheirName() {
        for (SoundSource channel : SoundSource.values()) {
            CycleProperty<SoundSource> property = CycleProperty.ofNames("direction", SoundSource.MASTER, List.of(SoundSource.values()), SoundSource::getName);
            property.set(channel);
            assertEquals(channel.getName(), property.getSerializedValue());
            assertEquals(channel, load(property, channel.getName()));
        }
    }

    @Test
    void unknownNamesBecomeTheDefaultValue() {
        CycleProperty<Direction> property = CycleProperty.ofEnum("direction", Direction.TOP_RIGHT);
        property.set(Direction.DOWN);
        assertEquals(Direction.TOP_RIGHT, load(property, "sideways"));
        assertTrue(property.isDefault());
    }

    @Test
    void goesThroughAllValuesInBothDirections() {
        CycleProperty<Direction> property = CycleProperty.ofEnum("direction", Direction.LEFT);
        assertEquals(Direction.DOWN, property.getPrevious());
        assertEquals(Direction.TOP_RIGHT, property.getNext());
        property.set(Direction.DOWN);
        assertEquals(Direction.LEFT, property.getNext());
        assertEquals(Direction.TOP_RIGHT, property.getPrevious());

        CycleProperty<String> texts = CycleProperty.ofNames("text", "a", List.of("a", "b", "c"), text -> text);
        texts.set("unknown");
        assertEquals("a", texts.getNext());
        assertEquals("c", texts.getPrevious());
        assertThrows(IllegalArgumentException.class, () -> CycleProperty.ofNames("text", "d", List.of("a"), text -> text));
    }

    private static <T> T load(CycleProperty<T> property, String name) {
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("direction", name);
        return property.deserialize(container).get();
    }

    private enum Direction {

        LEFT,
        TOP_RIGHT,
        DOWN

    }

}
