package de.keksuccino.persephone.level.entity;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EntityBatchTest {

    private final EntityBatch<String> batch = new EntityBatch<>();

    @BeforeAll
    static void createRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void everyTickStartsFromTheBeginning() {
        this.batch.add(Level.OVERWORLD, "a");
        this.batch.add(Level.NETHER, "b");
        this.batch.add(Level.OVERWORLD, "c");
        assertEquals(Map.of("minecraft:overworld", List.of("a", "c"), "minecraft:the_nether", List.of("b")), this.batch.takeAll());

        assertTrue(this.batch.isEmpty());
        this.batch.add(Level.END, "d");
        assertEquals(Map.of("minecraft:the_end", List.of("d")), this.batch.takeAll());
    }

    @Test
    void limitCountsForAllDimensionsTogether() {
        for (int i = 0; i < EntityBatch.MAX_SIZE; i++) {
            assertFalse(this.batch.isFull());
            this.batch.add(((i % 2) == 0) ? Level.OVERWORLD : Level.NETHER, "a");
        }
        assertTrue(this.batch.isFull());
        this.batch.add(Level.END, "too much");

        assertEquals(EntityBatch.MAX_SIZE, this.batch.takeAll().values().stream().mapToInt(List::size).sum());
        assertFalse(this.batch.isFull());
    }

}
