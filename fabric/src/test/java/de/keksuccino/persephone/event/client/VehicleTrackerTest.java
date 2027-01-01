package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VehicleTrackerTest {

    private static final int LONG_ENOUGH = VehicleTracker.MAX_TICKS_TO_FOLLOW + 5;

    private final List<String> happened = new ArrayList<>();
    private final VehicleTracker tracker = new VehicleTracker(vehicle -> this.happened.add("+" + name(vehicle)), vehicle -> this.happened.add("-" + name(vehicle)));
    private final Level overworld = TestInstances.allocate(ClientLevel.class);
    private final Level nether = TestInstances.allocate(ClientLevel.class);
    private final TestVehicle horse = this.create(1, this.overworld);
    private final TestVehicle boat = this.create(2, this.overworld);
    private Object session = new Object();

    @BeforeAll
    static void createRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private TestVehicle create(int id, Level level) {
        TestVehicle vehicle = TestInstances.allocate(TestVehicle.class);
        vehicle.uuid = new UUID(0L, id);
        vehicle.level = level;
        return vehicle;
    }

    private static String name(Entity vehicle) {
        return vehicle.getUUID().getLeastSignificantBits() + ((vehicle.level() == null) ? "?" : "");
    }

    private void tick(Level level, Entity vehicle) {
        this.tracker.onTick(this.session, level, vehicle);
    }

    private void assertHappened(String... expected) {
        assertEquals(List.of(expected), this.happened);
        this.happened.clear();
    }

    @Test
    void oldVehicleComesBeforeTheNewOne() {
        this.tick(this.overworld, null);
        this.tick(this.overworld, this.horse);
        this.tick(this.overworld, this.horse);
        this.assertHappened("+1");
        this.tick(this.overworld, this.boat);
        this.assertHappened("-1", "+2");
        this.tick(this.overworld, null);
        this.tick(this.overworld, null);
        this.assertHappened("-2");
    }

    @Test
    void vehicleFromBeforeTheStartOnlyCountsWhenThePlayerGetsOff() {
        this.tick(this.overworld, this.horse);
        this.assertHappened();
        this.tick(this.overworld, null);
        this.assertHappened("-1");
    }

    @Test
    void vehicleThatComesAlongIsStillTheSame() {
        this.tick(this.overworld, null);
        this.tick(this.overworld, this.horse);
        for (int i = 0; i < VehicleTracker.MAX_TICKS_TO_FOLLOW; i++) this.tick(this.nether, null);
        this.tick(this.nether, this.create(1, this.nether));
        this.assertHappened("+1");

        // It's in the same dimension again, so there is nothing to wait for
        this.tick(this.nether, null);
        this.assertHappened("-1");
    }

    @Test
    void vehicleThatStaysBehindIsGoneAfterAMoment() {
        this.tick(this.overworld, null);
        this.tick(this.overworld, this.horse);
        for (int i = 0; i < LONG_ENOUGH; i++) this.tick(this.nether, null);
        this.assertHappened("+1", "-1");
    }

    @Test
    void anotherVehicleInTheNewDimensionEndsTheWaiting() {
        this.tick(this.overworld, null);
        this.tick(this.overworld, this.horse);
        this.tick(this.nether, null);
        this.tick(this.nether, this.create(2, this.nether));
        this.assertHappened("+1", "-1", "+2");
    }

    @Test
    void leavingIsNoDismountAndJoiningOnAVehicleIsAMount() {
        this.tick(this.overworld, this.horse);
        this.tracker.onNoWorld();
        this.session = new Object();
        this.tick(this.overworld, this.horse);
        this.assertHappened("+1");

        // Without a tick in between, like proxies do it
        this.session = new Object();
        this.tick(this.overworld, null);
        this.assertHappened();
    }

    private static final class TestVehicle extends Horse {

        private UUID uuid;
        private Level level;

        private TestVehicle() {
            super(null, null);
        }

        @Override
        public UUID getUUID() {
            return this.uuid;
        }

        @Override
        public Level level() {
            return this.level;
        }

    }

}
