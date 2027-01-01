package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.raid.ActiveRaid;
import de.keksuccino.persephone.level.raid.RaidEvent;
import de.keksuccino.persephone.level.raid.RaidPacket;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class RaidEventsTest {

    private final List<String> log = new ArrayList<>();
    private final List<EventType.Listener> listeners = new ArrayList<>();

    @BeforeAll
    static void prepareRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanUp() {
        this.listeners.forEach(EventType.Listener::remove);
        assertFalse(ActiveRaid.EVENTS.hasListeners(), "The server would have to send raids forever");
        FakeLocalPlayer.leave();
    }

    @AfterAll
    static void closeGame() {
        FakeLocalPlayer.closeGame();
    }

    /** Logs the values of all variables every time one of the events happens. */
    private void logAll() {
        for (EventType<?> event : List.of(RaidEvents.STARTED, RaidEvents.FINISHED, RaidEvents.AREA_ENTERED, RaidEvents.AREA_LEFT)) {
            this.listeners.add(EventTrigger.of(event).listen(context -> this.log.add(event.getIdentifier() + " " + String.join(" ", event.getVariables().stream().map(Parameter::getName).map(context.getVariables()::get).toList()))));
        }
    }

    private void assertLog(String... entries) {
        assertEquals(List.of(entries), this.log);
        this.log.clear();
    }

    private static void joinWorld() {
        FakeLocalPlayer.join(Biomes.PLAINS);
        ClientExecutor.INSTANCE.runTasks();
        FakeLocalPlayer.endTick();
    }

    private static void receive(RaidEvent.Type type, int raidId, int currentWave, boolean victory) {
        ActiveRaid.update(new RaidPacket(type, raidId, 5, currentWave, null, victory));
        FakeLocalPlayer.endTick();
    }

    @Test
    void wholeRaid() {
        joinWorld();
        ActiveRaid.markAsKnown();
        this.logAll();
        FakeLocalPlayer.endTick();

        receive(RaidEvent.Type.STARTED, 1, 0, false);
        this.assertLog("raid_started 5");
        receive(RaidEvent.Type.UPDATED, 1, 2, false);
        receive(RaidEvent.Type.LEFT, 1, 0, false);
        this.assertLog("raid_area_left 2 5 0");
        receive(RaidEvent.Type.ENTERED, 1, 3, false);
        this.assertLog("raid_area_entered 3 5 0");
        receive(RaidEvent.Type.FINISHED, 1, 5, true);
        this.assertLog("raid_finished victory 5 5 0");
        receive(RaidEvent.Type.REMOVED, 1, 0, false);
        this.assertLog();

        receive(RaidEvent.Type.ENTERED, 2, 1, false);
        receive(RaidEvent.Type.FINISHED, 2, 1, false);
        this.assertLog("raid_area_entered 1 5 0", "raid_finished defeat 1 5 0");
    }

    @Test
    void raidThatIsAlreadyGoingOnDoesntCount() {
        joinWorld();
        this.logAll();
        FakeLocalPlayer.endTick();

        receive(RaidEvent.Type.ENTERED, 1, 3, false);
        this.assertLog();
        receive(RaidEvent.Type.LEFT, 1, 0, false);
        this.assertLog("raid_area_left 3 5 0");
        receive(RaidEvent.Type.ENTERED, 1, 3, false);
        this.assertLog("raid_area_entered 3 5 0");
    }

    @Test
    void raidAroundThePlayerCountsAfterJoining() {
        FakeLocalPlayer.leave();
        this.logAll();
        FakeLocalPlayer.endTick();

        joinWorld();
        receive(RaidEvent.Type.ENTERED, 1, 3, false);
        this.assertLog("raid_area_entered 3 5 0");
    }

    /** Another listener already asked for raids, so the server doesn't tell about the current one again. */
    @Test
    void leavingARaidThatWasAlreadyKnown() {
        joinWorld();
        receive(RaidEvent.Type.ENTERED, 1, 4, false);
        this.logAll();
        ClientExecutor.INSTANCE.runTasks();
        FakeLocalPlayer.endTick();

        receive(RaidEvent.Type.LEFT, 1, 0, false);
        this.assertLog("raid_area_left 4 5 0");
    }

}
