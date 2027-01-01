package de.keksuccino.persephone.player;

import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.scores.Scoreboard;

/**
 * Creates entities on the client with their real constructors. Has to get created before anything else that uses the registries of the game.
 */
public final class TestEntities {

    /** Only knows what entities need. */
    public final ClientLevel level;

    public TestEntities() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        FakeLevel fakeLevel = TestInstances.allocate(FakeLevel.class);
        fakeLevel.scoreboard = new Scoreboard();
        this.level = fakeLevel;
    }

    /**
     * Half a block wide and nearly two blocks high.
     */
    public ArmorStand createArmorStand(double x, double y, double z) {
        ArmorStand entity = new ArmorStand(EntityTypes.ARMOR_STAND, this.level);
        entity.setPos(x, y, z);
        return entity;
    }

    private static final class FakeLevel extends ClientLevel {

        private Scoreboard scoreboard;
        private int lastEntityId;

        private FakeLevel() {
            super(null, null, null, null, 0, 0, null, 0);
        }

        @Override
        public Scoreboard getScoreboard() {
            return this.scoreboard;
        }

        @Override
        public int getNextEntityId() {
            return ++this.lastEntityId;
        }

    }

}
