package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EndOfTickTest {

    private final EventType<String> event = EventType.<String>builder("persephone_test_end_of_tick", Availability.WORLD).build();
    private final List<String> log = new ArrayList<>();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void joinWorld() {
        FakeLocalPlayer.join(Biomes.PLAINS);
        ClientExecutor.TICK_END.runTasks();
    }

    @AfterAll
    static void closeGame() {
        FakeLocalPlayer.closeGame();
    }

    @Test
    void listenersRunInOrderAfterTheTick() {
        EndOfTick.fire(this.event, "without listeners");
        this.event.listen(text -> {
            this.log.add(text);
            // Happens in the same tick, so it has to wait for the next one
            if (text.equals("first")) EndOfTick.fire(this.event, "third");
        });
        EndOfTick.fire(this.event, "first");
        EndOfTick.fire(this.event, "second");
        assertEquals(List.of(), this.log);
        ClientExecutor.TICK_END.runTasks();
        assertEquals(List.of("first", "second"), this.log);
        ClientExecutor.TICK_END.runTasks();
        assertEquals(List.of("first", "second", "third"), this.log);
    }

    /** The first listener can leave the world, and everything after that would be about a player that doesn't exist anymore. */
    @Test
    void nothingHappensAfterLeavingTheWorld() {
        this.event.listen(text -> {
            this.log.add(text);
            if (text.equals("leave")) FakeLocalPlayer.leave();
            if (text.equals("switch")) FakeLocalPlayer.join(Biomes.DESERT);
        });
        for (String reason : List.of("leave", "switch")) {
            FakeLocalPlayer.join(Biomes.PLAINS);
            EndOfTick.fire(this.event, reason);
            EndOfTick.fire(this.event, "after " + reason);
            ClientExecutor.TICK_END.runTasks();
        }
        FakeLocalPlayer.leave();
        EndOfTick.fire(this.event, "outside of a world");
        ClientExecutor.TICK_END.runTasks();
        assertEquals(List.of("leave", "switch"), this.log);
    }

}
