package de.keksuccino.persephone.level.raid;

import de.keksuccino.persephone.networking.PacketCodec;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RaidPacketTest {

    private static final RaidSnapshot.Raider PILLAGER = new RaidSnapshot.Raider(Identifier.withDefaultNamespace("pillager"), new UUID(1L, 2L));
    private static final RaidSnapshot SNAPSHOT = new RaidSnapshot(7, 3, List.of(PILLAGER, new RaidSnapshot.Raider(Identifier.fromNamespaceAndPath("mymod", "boss"), new UUID(3L, 4L))));

    private final PacketCodec<RaidPacket> codec = PacketCodec.json(RaidPacket.class);

    @ParameterizedTest
    @EnumSource(RaidEvent.Type.class)
    void eventsSurviveTheNetwork(RaidEvent.Type type) throws Exception {
        RaidEvent event = new RaidEvent(type, 42, type.hasSnapshot() ? SNAPSHOT : null, type == RaidEvent.Type.FINISHED);

        assertEquals(event, this.codec.decode(this.codec.encode(RaidPacket.of(event))).toEvent());
    }

    @Test
    void eventsOfNewerVersionsGetIgnored() throws Exception {
        assertNull(this.codec.decode("{\"type\":\"EXPLODED\",\"raidId\":3,\"totalWaves\":5}").toEvent());
        assertNull(this.codec.decode("{}").toEvent());
    }

    @Test
    void invalidContentGetsSkipped() throws Exception {
        String pillager = "{\"type\":\"minecraft:pillager\",\"uuid\":\"" + PILLAGER.uuid() + "\"}";
        RaidPacket packet = this.codec.decode("{\"type\":\"UPDATED\",\"totalWaves\":2,\"currentWave\":-1,\"raiders\":[null,{},{\"type\":\"no id!\",\"uuid\":\"" + PILLAGER.uuid() + "\"}," + pillager + "]}");

        assertEquals(new RaidEvent(RaidEvent.Type.UPDATED, 0, new RaidSnapshot(2, 0, List.of(PILLAGER)), false), packet.toEvent());
        assertEquals(new RaidSnapshot(0, 0, List.of()), this.codec.decode("{\"type\":\"ENTERED\"}").toEvent().raid());
    }

}
