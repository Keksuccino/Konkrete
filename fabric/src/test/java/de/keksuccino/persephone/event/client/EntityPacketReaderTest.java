package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.level.entity.EntityDeathsPacket;
import de.keksuccino.persephone.level.entity.EntitySpawnsPacket;
import de.keksuccino.persephone.networking.PacketCodec;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EntityPacketReaderTest {

    private static final UUID ID = new UUID(1L, 2L);
    private static final String PIG = "{\"type\":\"minecraft:pig\",\"uuid\":\"" + ID + "\",\"x\":3.0,\"y\":64.0,\"z\":-4.0";

    private final EntityPacketReader reader = new EntityPacketReader(Level.OVERWORLD, new Vec3(0.0D, 64.0D, 0.0D));

    @BeforeAll
    static void createRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private List<EntityEvents.EntityInfo> readSpawns(String json) throws Exception {
        return this.reader.readSpawns(PacketCodec.json(EntitySpawnsPacket.class).decode(json));
    }

    private List<EntityEvents.EntityDeath> readDeaths(String json) throws Exception {
        return this.reader.readDeaths(PacketCodec.json(EntityDeathsPacket.class).decode(json));
    }

    @Test
    void onlyTheDimensionOfThePlayerHasADistance() throws Exception {
        ResourceKey<Level> moon = ResourceKey.create(Registries.DIMENSION, Identifier.parse("mymod:moon"));
        Vec3 position = new Vec3(3.0D, 64.0D, -4.0D);
        assertEquals(List.of(new EntityEvents.EntityInfo(EntityTypes.PIG, ID, Level.OVERWORLD, position, 5.0D), new EntityEvents.EntityInfo(EntityTypes.PIG, ID, moon, position, null)), this.readSpawns("{\"spawns\":{\"minecraft:overworld\":[" + PIG + "}],\"mymod:moon\":[" + PIG + "}]}}"));
    }

    @Test
    void everythingThatMakesNoSenseGetsSkipped() throws Exception {
        assertEquals(List.of(), this.readSpawns("{}"));
        assertEquals(List.of(), this.readDeaths("{}"));
        String entries = "null,{}," + PIG.replace("minecraft:pig", "mymod:unknown") + "}," + PIG.replace("minecraft:pig", "no id!") + "}," + PIG.replace("3.0", "1e999") + "}," + PIG.replace("3.0", "1e300") + "},{\"type\":\"minecraft:pig\"}," + PIG + "}";
        assertEquals(1, this.readSpawns("{\"spawns\":{\"no id!\":[" + PIG + "}],\"minecraft:the_end\":null,\"minecraft:overworld\":[" + entries + "]}}").size());
    }

    @Test
    void deathsHaveEverythingThatTheServerKnows() throws Exception {
        String killer = "\"killer\":{\"type\":\"minecraft:player\",\"uuid\":\"" + ID + "\",\"name\":\"§c$$Steve\"}";
        EntityEvents.EntityDeath death = this.readDeaths("{\"deaths\":{\"minecraft:overworld\":[" + PIG + ",\"damageType\":\"minecraft:arrow\"," + killer + "}]}}").getFirst();
        assertEquals(DamageTypes.ARROW, death.damageType());
        assertEquals(new EntityEvents.Killer(EntityTypes.PLAYER, ID, "$$Steve"), death.killer());

        EntityEvents.EntityDeath withoutKiller = this.readDeaths("{\"deaths\":{\"minecraft:overworld\":[" + PIG + "}]}}").getFirst();
        assertNull(withoutKiller.damageType());
        assertNull(withoutKiller.killer());
    }

    @Test
    void killersWithoutOwnNameHaveTheNameOfTheirType() throws Exception {
        String killer = "\"killer\":{\"type\":\"minecraft:zombie\",\"uuid\":\"" + ID + "\"}";
        EntityEvents.EntityDeath death = this.readDeaths("{\"deaths\":{\"minecraft:overworld\":[" + PIG + "," + killer + "}]}}").getFirst();
        assertEquals(EntityTypes.ZOMBIE.getDescription().getString(), death.killer().name());
    }

}
