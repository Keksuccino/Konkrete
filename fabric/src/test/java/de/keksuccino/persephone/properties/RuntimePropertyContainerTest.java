package de.keksuccino.persephone.properties;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RuntimePropertyContainerTest {

    @Test
    void wrongTypesCountAsMissing() {
        RuntimePropertyContainer container = new RuntimePropertyContainer().putProperty("time", 1.5F).putProperty("done", true);
        assertEquals(1.5F, container.getProperty("time", Float.class));
        assertNull(container.getIntegerProperty("time"));
        assertNull(container.getStringProperty("missing"));
        assertEquals(Boolean.TRUE, container.getBooleanProperty("done"));
        assertFalse(container.putProperty("done", null).hasProperty("done"));
    }

    @Test
    void existingValuesWinIfOnlyMissingOnesGetAdded() {
        RuntimePropertyContainer container = new RuntimePropertyContainer();
        List<String> added = container.putPropertyIfAbsentAndGet("list", new ArrayList<>());
        added.add("a");
        assertSame(added, container.putPropertyIfAbsentAndGet("list", new ArrayList<>()));
        assertSame(added, container.putPropertyIfAbsent("list", "b").getProperty("list", List.class));
    }

}
