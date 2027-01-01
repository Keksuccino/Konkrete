package de.keksuccino.persephone.player;

import de.keksuccino.persephone.item.ItemStackUtils;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.creaking.Creaking;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The camera is at 0.5, 65.5, 0.5 and looks to the north, which is the negative Z direction. Armor stands are half a block wide and nearly two blocks high.
 */
class VisibleEntitiesTest {

    private static final Vec3 CAMERA = new Vec3(0.5D, 65.5D, 0.5D);

    private final TestEntities entities = new TestEntities();
    private final TestBlocks blocks = new TestBlocks();
    private final FakePlayer player = TestInstances.allocate(FakePlayer.class);
    private double previousViewScale;

    @BeforeEach
    void setUp() {
        this.player.gameMode = GameType.SURVIVAL;
        this.previousViewScale = Entity.getViewScale();
        Entity.setViewScale(1.0D);
    }

    @AfterEach
    void cleanUp() {
        Entity.setViewScale(this.previousViewScale);
    }

    /**
     * @param fov From the top to the bottom of the screen, in degrees.
     */
    private CameraView createView(float fov, double maxDistance) {
        // The same kind of matrix as in the game, where near and far are swapped
        Frustum frustum = new Frustum(new Matrix4f().setPerspective((float)Math.toRadians(fov), 16.0F / 9.0F, 1024.0F, 0.05F, true), new Matrix4f());
        frustum.prepare(CAMERA.x, CAMERA.y, CAMERA.z);
        return new CameraView(this.player, this.player, CAMERA, frustum, this.blocks::getSection, maxDistance);
    }

    private boolean canSee(Entity entity) {
        return this.createView(70.0F, 200.0D).canSee(entity);
    }

    private boolean canSeeArmorStand(double x, double y, double z) {
        return this.canSee(this.entities.createArmorStand(x, y, z));
    }

    /** Right in front of the camera, 10 blocks away. */
    private ExperienceOrb createOrb() {
        ExperienceOrb orb = new ExperienceOrb(EntityTypes.EXPERIENCE_ORB, this.entities.level);
        orb.setPos(0.5D, 65.0D, -10.0D);
        return orb;
    }

    // ---------------------------------------- Picture ----------------------------------------

    @ParameterizedTest
    @CsvSource({
            "0.5, 64, -10, true", "0.5, 64, 11, false",
            // To the sides
            "-12, 64, -10, true", "13, 64, -10, true", "-14, 64, -10, false", "15, 64, -10, false",
            // Above and below. Only the head or the feet are in the picture at the borders.
            "0.5, 72, -10, true", "0.5, 74, -10, false", "0.5, 57, -10, true", "0.5, 55, -10, false"
    })
    void entitiesHaveToBeInThePicture(double x, double y, double z, boolean visible) {
        assertEquals(visible, this.canSeeArmorStand(x, y, z));
    }

    @Test
    void zoomMakesThePictureSmaller() {
        ArmorStand entity = this.entities.createArmorStand(-5.0D, 64.0D, -10.0D);
        assertTrue(this.createView(70.0F, 200.0D).canSee(entity));
        assertFalse(this.createView(7.0F, 200.0D).canSee(entity));
    }

    @Test
    void distanceHasTwoLimits() {
        ArmorStand entity = this.entities.createArmorStand(0.5D, 64.0D, -49.5D);
        assertTrue(this.createView(70.0F, 50.0D).canSee(entity));
        assertFalse(this.createView(70.0F, 49.0D).canSee(entity));
        assertFalse(this.createView(70.0F, Double.NaN).canSee(entity));

        // Small entities disappear much earlier, depending on the video settings
        ExperienceOrb orb = this.createOrb();
        assertTrue(this.canSee(orb));
        Entity.setViewScale(0.2D);
        assertFalse(this.canSee(orb));
    }

    @Test
    void ownPlayerAndViewerDontCount() {
        ArmorStand entity = this.entities.createArmorStand(0.5D, 64.0D, -10.0D);
        assertTrue(this.canSee(entity));
        // Spectators look through the eyes of the entity
        Frustum frustum = new Frustum(new Matrix4f(), new Matrix4f());
        assertFalse(new CameraView(this.player, entity, CAMERA, frustum, this.blocks::getSection, 200.0D).canSee(entity));
        assertFalse(new CameraView(this.player, entity, CAMERA, frustum, this.blocks::getSection, 200.0D).canSee(this.player));
    }

    @Test
    void findsAllOfThem() {
        ArmorStand near = this.entities.createArmorStand(0.5D, 64.0D, -5.0D);
        ArmorStand behindCamera = this.entities.createArmorStand(0.5D, 64.0D, 5.0D);
        // Other entities never hide something
        ArmorStand far = this.entities.createArmorStand(0.5D, 64.0D, -20.0D);
        assertEquals(List.of(near, far), VisibleEntities.find(this.createView(70.0F, 200.0D), List.of(near, behindCamera, far)));
    }

    // ---------------------------------------- Blocks ----------------------------------------

    @Test
    void wallsHideEntities() {
        this.blocks.fillWall(-20, 50, 20, 80, -5, Blocks.STONE.defaultBlockState());
        assertFalse(this.canSeeArmorStand(0.5D, 64.0D, -10.0D));
        assertTrue(this.canSeeArmorStand(0.5D, 64.0D, -3.0D));

        // A window in front of the head
        this.blocks.set(0, 65, -5, Blocks.GLASS.defaultBlockState());
        assertTrue(this.canSeeArmorStand(0.5D, 64.0D, -10.0D));
        assertFalse(this.canSeeArmorStand(5.5D, 64.0D, -10.0D));
    }

    @Test
    void oneVisiblePartIsEnough() {
        // Hides everything except for the head
        this.blocks.fillWall(-20, 50, 20, 64, -9, Blocks.STONE.defaultBlockState());
        assertTrue(this.canSeeArmorStand(0.5D, 64.0D, -10.5D));
        this.blocks.fillWall(-20, 50, 20, 65, -9, Blocks.STONE.defaultBlockState());
        assertFalse(this.canSeeArmorStand(0.5D, 64.0D, -10.5D));

        // Hides everything except for the right side
        this.blocks.fillWall(-20, 50, 20, 80, -9, Blocks.AIR.defaultBlockState());
        this.blocks.fillWall(-20, 50, 0, 80, -9, Blocks.STONE.defaultBlockState());
        assertTrue(this.canSeeArmorStand(1.05D, 64.0D, -10.5D));
        assertFalse(this.canSeeArmorStand(0.5D, 64.0D, -10.5D));
    }

    @Test
    void smallEntitiesWorkToo() {
        ExperienceOrb orb = this.createOrb();
        assertTrue(this.canSee(orb));
        this.blocks.fillWall(-2, 60, 2, 70, -5, Blocks.STONE.defaultBlockState());
        assertFalse(this.canSee(orb));
    }

    /** Like arrows that stick in the ceiling, and the knots of leads on fences. */
    @Test
    void entitiesCanHaveTheirMiddleInsideOfABlock() {
        ExperienceOrb orb = this.createOrb();
        orb.setPos(0.5D, 65.95D, -9.5D);
        this.blocks.set(0, 66, -10, Blocks.STONE.defaultBlockState());
        assertTrue(this.canSee(orb));
        orb.setPos(0.5D, 66.25D, -9.5D);
        assertFalse(this.canSee(orb));
        this.blocks.set(0, 66, -10, Blocks.OAK_FENCE.defaultBlockState());
        assertTrue(this.canSee(orb));
    }

    // ---------------------------------------- Invisible Entities ----------------------------------------

    @Test
    void invisibleEntitiesNeedSomethingToSee() {
        ArmorStand entity = this.entities.createArmorStand(0.5D, 64.0D, -10.0D);
        entity.setInvisible(true);
        assertFalse(this.canSee(entity));

        entity.setGlowingTag(true);
        assertTrue(this.canSee(entity));
        entity.setGlowingTag(false);

        // A name alone only gets shown if it's turned on
        entity.setCustomName(Component.literal("Floating text"));
        assertFalse(this.canSee(entity));
        entity.setCustomNameVisible(true);
        assertTrue(this.canSee(entity));
        entity.setCustomNameVisible(false);

        entity.setItemSlot(EquipmentSlot.HEAD, ItemStackUtils.createDisplayStack(Items.DIAMOND_HELMET));
        assertTrue(this.canSee(entity));
        entity.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);

        assertFalse(this.canSee(entity));
        this.player.gameMode = GameType.SPECTATOR;
        assertTrue(this.canSee(entity));
    }

    @Test
    void invisibleCreakingsOnlyShowTheirEyesWhileTheyAreActive() {
        Creaking creaking = new Creaking(EntityTypes.CREAKING, this.entities.level);
        creaking.setPos(0.5D, 64.0D, -10.0D);
        creaking.setInvisible(true);
        assertFalse(this.canSee(creaking));
        creaking.setIsActive(true);
        assertTrue(this.canSee(creaking));
    }

    /** The game only makes mobs, players and item frames invisible. */
    @Test
    void otherEntitiesCantBeInvisible() {
        ExperienceOrb orb = this.createOrb();
        orb.setInvisible(true);
        assertTrue(this.canSee(orb));

        Interaction interaction = new Interaction(EntityTypes.INTERACTION, this.entities.level);
        interaction.setPos(0.5D, 65.0D, -10.0D);
        assertFalse(this.canSee(interaction));
    }

    private static final class FakePlayer extends Player {

        private GameType gameMode;

        private FakePlayer() {
            super(null, null);
        }

        @Override
        public GameType gameMode() {
            return this.gameMode;
        }

    }

}
