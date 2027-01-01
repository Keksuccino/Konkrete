package de.keksuccino.persephone.player;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VisibleEntityTrackerTest {

    private final TestEntities entities = new TestEntities();
    private final Entity first = this.entities.createArmorStand(3.0D, 64.0D, 4.0D);
    private final Entity second = this.entities.createArmorStand(0.0D, 64.0D, 10.0D);
    private final List<String> log = new ArrayList<>();
    private final List<VisibleEntityTracker.SeenEntity> reported = new ArrayList<>();
    private VisibleEntityTracker.Sight sight = see();
    private VisibleEntityTracker tracker;

    @AfterEach
    void stop() {
        if (this.tracker != null) this.tracker.stop();
    }

    private static VisibleEntityTracker.Sight see(Entity... entities) {
        return new VisibleEntityTracker.Sight(List.of(entities), new Vec3(0.0D, 64.0D, 0.0D));
    }

    private void start() {
        this.tracker = new VisibleEntityTracker(() -> this.sight, new VisibleEntityTracker.Listener() {

            @Override
            public void onEntityEntered(@NotNull VisibleEntityTracker.SeenEntity entity) {
                this.report("entered ", entity);
            }

            @Override
            public void onEntityLeft(@NotNull VisibleEntityTracker.SeenEntity entity) {
                this.report("left ", entity);
            }

            private void report(String change, VisibleEntityTracker.SeenEntity entity) {
                reported.add(entity);
                log.add(change + (entity.entity().getUUID().equals(first.getUUID()) ? "first" : "second"));
            }

        });
    }

    /**
     * @param sight NULL if nobody knows what the player sees.
     */
    private void assertChanges(VisibleEntityTracker.Sight sight, String... changes) {
        this.sight = sight;
        ClientHooks.TICK_END.run();
        assertEquals(List.of(changes), this.log);
        this.log.clear();
    }

    @Test
    void tellsAboutChangesOnly() {
        this.sight = see(this.first);
        this.start();
        assertEquals(1, this.tracker.getEntities().size());
        this.assertChanges(see(this.first));
        this.assertChanges(see(this.first, this.second), "entered second");
        this.assertChanges(see(this.second), "left first");
        // The old things always come first
        this.assertChanges(see(this.first), "left second", "entered first");
        this.assertChanges(see(), "left first");
        assertEquals(List.of(), this.tracker.getEntities());
    }

    @Test
    void entitiesThatLeftStillHaveTheirLastVisiblePosition() {
        this.start();
        this.assertChanges(see(this.first), "entered first");
        assertEquals(new VisibleEntityTracker.SeenEntity(this.first, new Vec3(3.0D, 64.0D, 4.0D), 5.0D), this.reported.getLast());

        this.first.setPos(0.0D, 64.0D, 7.0D);
        this.assertChanges(see(this.first));
        this.first.setPos(100.0D, 64.0D, 0.0D);
        this.assertChanges(see(), "left first");
        assertEquals(new VisibleEntityTracker.SeenEntity(this.first, new Vec3(0.0D, 64.0D, 7.0D), 7.0D), this.reported.getLast());
    }

    /** That's what happens if the server sends an entity again. */
    @Test
    void newObjectsOfTheSameEntityChangeNothing() {
        this.sight = see(this.first);
        this.start();
        Entity copy = this.entities.createArmorStand(3.0D, 64.0D, 4.0D);
        copy.setUUID(this.first.getUUID());
        this.assertChanges(see(copy));
        assertSame(copy, this.tracker.getEntities().getFirst().entity());
    }

    @Test
    void nothingChangesWhileNobodyKnowsWhatThePlayerSees() {
        this.sight = see(this.first);
        this.start();
        this.assertChanges(null);
        this.assertChanges(see(this.first));
        this.assertChanges(null);
        this.assertChanges(see(this.second), "left first", "entered second");
    }

    /** For example if the tracker starts while the game is paused. */
    @Test
    void firstKnownEntitiesAreNoChange() {
        this.sight = null;
        this.start();
        this.assertChanges(null);
        this.assertChanges(see(this.first));
        this.assertChanges(see(this.first, this.second), "entered second");
    }

    @Test
    void listenerCanStopTheTracker() {
        List<Entity> entered = new ArrayList<>();
        this.tracker = new VisibleEntityTracker(() -> this.sight, new VisibleEntityTracker.Listener() {

            @Override
            public void onEntityEntered(@NotNull VisibleEntityTracker.SeenEntity entity) {
                entered.add(entity.entity());
                tracker.stop();
            }

        });
        this.sight = see(this.first, this.second);
        ClientHooks.TICK_END.run();
        this.sight = see();
        ClientHooks.TICK_END.run();
        this.sight = see(this.second);
        ClientHooks.TICK_END.run();
        assertEquals(List.of(this.first), entered);
        assertEquals(List.of(), this.tracker.getEntities());
    }

}
