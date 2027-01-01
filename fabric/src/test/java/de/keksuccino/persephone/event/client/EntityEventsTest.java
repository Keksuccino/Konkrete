package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.player.TestEntities;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the setups of users get from the events.
 */
class EntityEventsTest {

    private static final UUID ID = new UUID(1L, 2L);
    private static final UUID KILLER_ID = new UUID(3L, 4L);

    @BeforeAll
    static void createRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterAll
    static void closeGame() {
        FakeLocalPlayer.closeGame();
    }

    /**
     * Also checks that every value fits to the description of its variable.
     */
    private static <T> Map<String, String> readVariables(EventType<T> event, T data) {
        Map<String, String> values = new LinkedHashMap<>();
        EventType.Listener listener = EventTrigger.of(event).listen(context -> {
            for (Parameter variable : event.getVariables()) {
                String value = context.getVariables().get(variable.getName());
                assertTrue(variable.isValid(value), variable.getName() + " = " + value);
                values.put(variable.getName(), value);
            }
        });
        event.fire(data);
        listener.remove();
        return values;
    }

    @Test
    void spawnInTheSameDimension() {
        Map<String, String> values = readVariables(EntityEvents.SPAWNED, new EntityEvents.EntityInfo(EntityTypes.PIG, ID, Level.OVERWORLD, new Vec3(3.0D, 64.5D, -4.0D), 5.0D));
        assertEquals(Map.of("entity_key", "minecraft:pig", "entity_uuid", ID.toString(), "entity_pos_x", "3", "entity_pos_y", "64.5", "entity_pos_z", "-4", "distance_to_player", "5", "dimension_key", "minecraft:overworld", "is_same_dimension_as_player", "true"), values);
    }

    @Test
    void deathInAnotherDimensionWithoutKiller() {
        EntityEvents.EntityInfo pig = new EntityEvents.EntityInfo(EntityTypes.PIG, ID, Level.NETHER, new Vec3(3.0D, 64.5D, -4.0D), null);
        Map<String, String> values = readVariables(EntityEvents.DIED, new EntityEvents.EntityDeath(pig, null, null));
        Map<String, String> expected = new LinkedHashMap<>(Map.of("entity_key", "minecraft:pig", "entity_uuid", ID.toString(), "death_pos_x", "3", "death_pos_y", "64.5", "death_pos_z", "-4", "dimension_key", "minecraft:the_nether", "is_same_dimension_as_player", "false"));
        for (String missing : new String[] {"distance_to_player", "damage_type", "entity_killed_by_name", "entity_killed_by_key", "entity_killed_by_uuid"}) expected.put(missing, "");
        assertEquals(expected, values);
    }

    @Test
    void killersKeepTheirNameLikeItIs() {
        EntityEvents.EntityInfo pig = new EntityEvents.EntityInfo(EntityTypes.PIG, ID, Level.OVERWORLD, Vec3.ZERO, 0.0D);
        Map<String, String> values = readVariables(EntityEvents.DIED, new EntityEvents.EntityDeath(pig, DamageTypes.ARROW, new EntityEvents.Killer(EntityTypes.PLAYER, KILLER_ID, "$$entity_key \"{")));
        assertEquals("minecraft:arrow", values.get("damage_type"));
        assertEquals("$$entity_key \"{", values.get("entity_killed_by_name"));
        assertEquals("minecraft:player", values.get("entity_killed_by_key"));
        assertEquals(KILLER_ID.toString(), values.get("entity_killed_by_uuid"));
    }

    /** The entity can be somewhere else when someone reads the variables. */
    @Test
    void nearbyEntitiesKeepTheValuesFromTheirMoment() {
        EntityEvents.NearbyEntity horse = new EntityEvents.NearbyEntity(TestInstances.allocate(TestHorse.class), ID, "Bella", new Vec3(1.5D, 64.0D, 2.0D));
        Map<String, String> expected = Map.of("entity_key", "minecraft:horse", "entity_name", "Bella", "entity_uuid", ID.toString(), "entity_pos_x", "1.5", "entity_pos_y", "64", "entity_pos_z", "2");
        assertEquals(expected, readVariables(EntityEvents.INTERACTED, horse));
        assertEquals(expected, readVariables(EntityEvents.MOUNTED, horse));
        assertEquals(expected, readVariables(EntityEvents.DISMOUNTED, horse));
    }

    @Test
    void nothingIsMountedAfterAListenerLeftTheWorld() {
        TestEntities entities = new TestEntities();
        List<String> log = new ArrayList<>();
        FakeLocalPlayer player = FakeLocalPlayer.join(Biomes.PLAINS);
        EventType.Listener dismounted = EntityEvents.DISMOUNTED.listen(vehicle -> {
            log.add("dismounted");
            FakeLocalPlayer.leave();
        });
        EventType.Listener mounted = EntityEvents.MOUNTED.listen(vehicle -> log.add("mounted"));
        FakeLocalPlayer.endTick();

        // Right from one vehicle to the next one
        for (int i = 0; i < 2; i++) {
            TestInstances.setField(Entity.class, "vehicle", player, entities.createArmorStand(0.0D, 64.0D, 0.0D));
            FakeLocalPlayer.endTick();
        }
        dismounted.remove();
        mounted.remove();
        assertEquals(List.of("mounted", "dismounted"), log);
    }

    private static final class TestHorse extends Horse {

        private TestHorse() {
            super(null, null);
        }

        @Override
        public EntityType<?> getType() {
            return EntityTypes.HORSE;
        }

    }

}
