package de.keksuccino.persephone.level;

import de.keksuccino.persephone.testing.TestLevel;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class EntityUtilsTest {

    private final TestLevel level = TestLevel.create();

    @BeforeAll
    static void createRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /**
     * The player stands at 0, 64, 0. Pigs are 0.9 blocks wide and high.
     */
    private boolean isNearby(EntityType<?> type, double x, double y, double z, double radius) {
        this.level.addEntity(type, new Vec3(x, y, z));
        return EntityUtils.isNearby(this.level.addPlayer(new Vec3(0.0D, 64.0D, 0.0D)), type, radius);
    }

    @ParameterizedTest
    @CsvSource({
            "10.4, 64, 0, 10, true", "10.5, 64, 0, 10, false", "10.5, 64, 0, 10.1, true",
            "-9, 73, 9, 10, true", "0, 74.1, 0, 10, false", "0, 53.2, 0, 10, true", "0, 53, 0, 10, false",
            "0.1, 64, 0.1, 0, false", "0.1, 63.5, 0.1, 0, true"
    })
    void searchesInABoxThatTheEntityHasToTouch(double x, double y, double z, double radius, boolean nearby) {
        assertEquals(nearby, this.isNearby(EntityTypes.PIG, x, y, z, radius));
    }

    @ParameterizedTest
    @CsvSource({"17.5, 64, 0, true", "0, 64, -17.5, true", "0, 46.5, 0, true", "18.5, 64, 0, false", "0, 45.5, 0, false"})
    void bigEntitiesCountAsSoonAsTheirBorderIsInTheArea(double x, double y, double z, boolean nearby) {
        assertEquals(nearby, this.isNearby(EntityTypes.ENDER_DRAGON, x, y, z, 10.0D));
    }

    @Test
    void onlyOtherEntitiesOfTheTypeCount() {
        this.level.addEntity(EntityTypes.COW, new Vec3(1.0D, 64.0D, 0.0D));
        TestLevel.TestPlayer player = this.level.addPlayer(new Vec3(0.0D, 64.0D, 0.0D));

        assertTrue(EntityUtils.isNearby(player, EntityTypes.COW, 10.0D));
        assertFalse(EntityUtils.isNearby(player, EntityTypes.PIG, 10.0D));
        assertFalse(EntityUtils.isNearby(player, EntityTypes.PLAYER, 10.0D));

        this.level.addPlayer(new Vec3(2.0D, 64.0D, 0.0D));
        assertTrue(EntityUtils.isNearby(player, EntityTypes.PLAYER, 10.0D));
    }

    /**
     * Without a limit, the last ones would need minutes or never end.
     */
    @ParameterizedTest
    @ValueSource(doubles = {512.0D, 1.0E6D, 1.0E12D, Double.MAX_VALUE, Double.POSITIVE_INFINITY})
    void hugeRadiusesAreLimited(double radius) {
        assertTimeoutPreemptively(Duration.ofSeconds(5L), () -> {
            assertFalse(this.isNearby(EntityTypes.PIG, 600.0D, 64.0D, 0.0D, radius));
            assertTrue(this.isNearby(EntityTypes.PIG, 500.0D, 64.0D, 0.0D, radius));
        });
    }

    @ParameterizedTest
    @ValueSource(doubles = {-0.1D, -10.0D, Double.NEGATIVE_INFINITY, Double.NaN})
    void nothingIsInARadiusThatMakesNoSense(double radius) {
        assertFalse(this.isNearby(EntityTypes.PIG, 0.0D, 64.0D, 0.0D, radius));
    }

}
