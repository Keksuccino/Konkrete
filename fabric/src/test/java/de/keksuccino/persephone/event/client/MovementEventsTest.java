package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.placeholder.LocalVariables;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MovementEventsTest {

    private final List<String> log = new ArrayList<>();
    private final List<EventType.Listener> listeners = new ArrayList<>();
    private FakeBlockWorld world;

    @BeforeEach
    void joinWorld() {
        this.world = FakeBlockWorld.join();
    }

    @AfterEach
    void closeGame() {
        this.listeners.forEach(EventType.Listener::remove);
        FakeBlockWorld.closeGame();
    }

    private void assertLog(String... entries) {
        FakeBlockWorld.tick();
        assertEquals(List.of(entries), this.log);
        this.log.clear();
    }

    /** Logs all variables every time the event happens. */
    private void logVariables(EventType<?> event) {
        this.listeners.add(EventTrigger.of(event).listen(context -> {
            LocalVariables variables = context.getVariables();
            this.log.add(event.getIdentifier() + " " + String.join(" ", event.getVariables().stream().map(variable -> variables.get(variable.getName())).toList()));
        }));
    }

    @Test
    void runningStartsAndStops() {
        this.listeners.add(MovementEvents.STARTED_RUNNING.listen(player -> this.log.add("started")));
        this.listeners.add(MovementEvents.STOPPED_RUNNING.listen(player -> this.log.add("stopped")));
        this.assertLog();
        this.world.player.sprinting = true;
        this.assertLog("started");
        this.assertLog();
        this.world.player.sprinting = false;
        this.assertLog("stopped");
    }

    // ---------------------------------------- Fluids ----------------------------------------

    @Test
    void fluidsAreOnlyEnteredFromOutsideAndKnownAfterLeaving() {
        Fluid[] current = {Fluids.EMPTY};
        EventType<Fluid> entered = ClientEvents.<Fluid>builder("test_fluid_entered", MovementEvents.STARTED_SWIMMING.getCategory(), MovementEvents.STARTED_SWIMMING.getAvailability().getFirst()).source(MovementEvents.fluidEntered(player -> current[0])).build();
        EventType<Fluid> left = ClientEvents.<Fluid>builder("test_fluid_left", MovementEvents.STARTED_SWIMMING.getCategory(), MovementEvents.STARTED_SWIMMING.getAvailability().getFirst()).source(MovementEvents.fluidLeft(player -> current[0])).build();
        this.listeners.add(entered.listen(fluid -> this.log.add("entered " + ((fluid == Fluids.WATER) ? "water" : "lava"))));
        this.listeners.add(left.listen(fluid -> this.log.add("left " + ((fluid == Fluids.WATER) ? "water" : "lava"))));
        this.assertLog();
        current[0] = Fluids.WATER;
        this.assertLog("entered water");
        current[0] = Fluids.LAVA;
        this.assertLog();
        current[0] = Fluids.EMPTY;
        this.assertLog("left lava");

        current[0] = Fluids.WATER;
        this.assertLog("entered water");
        FakeBlockWorld.leave();
        this.assertLog();
        // The first one after joining
        this.world = FakeBlockWorld.join();
        this.assertLog("entered water");
    }

    // ---------------------------------------- Position ----------------------------------------

    @Test
    void positionsKnowTheOldAndTheNewBlock() {
        this.logVariables(MovementEvents.BLOCK_POSITION_CHANGED);
        this.world.player.pos = new BlockPos(1, 64, -3);
        this.assertLog();
        this.world.player.pos = new BlockPos(2, 65, -4);
        this.assertLog("position_changed 1 64 -3 2 65 -4");
        this.assertLog();
    }

    @Test
    void positionsWhileTheWorldLoadsDontCount() {
        this.logVariables(MovementEvents.BLOCK_POSITION_CHANGED);
        this.world.player.pos = new BlockPos(1, 64, 1);
        this.assertLog();

        // Respawning
        this.world.setLoaded(false);
        this.world.player.pos = BlockPos.ZERO;
        this.assertLog();
        this.world.player.pos = new BlockPos(9, 70, 9);
        this.world.setLoaded(true);
        this.assertLog("position_changed 1 64 1 9 70 9");
    }

    @Test
    void positionsOfDifferentDimensionsAndWorldsDontMix() {
        this.logVariables(MovementEvents.BLOCK_POSITION_CHANGED);
        this.world.player.pos = new BlockPos(80, 64, 80);
        this.assertLog();
        this.world.level.dimension = Level.NETHER;
        this.world.player.pos = new BlockPos(10, 64, 10);
        this.assertLog();
        this.world.player.pos = new BlockPos(11, 64, 10);
        this.assertLog("position_changed 10 64 10 11 64 10");

        FakeBlockWorld.leave();
        this.assertLog();
        this.world = FakeBlockWorld.join();
        this.world.player.pos = new BlockPos(5, 5, 5);
        this.assertLog();
        this.world.player.pos = new BlockPos(5, 6, 5);
        this.assertLog("position_changed 5 5 5 5 6 5");
    }

}
