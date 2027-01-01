package de.keksuccino.persephone.condition.conditions;

import com.mojang.authlib.GameProfile;
import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.item.ItemStackUtils;
import de.keksuccino.persephone.testing.TestInstances;
import de.keksuccino.persephone.threading.MainThread;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class PlayerConditionsTest {

    private TestPlayer player;

    @BeforeAll
    static void registerConditions() {
        BuiltInConditions.register();
    }

    @BeforeEach
    void createPlayer() {
        MainThread.setSide(new MainThread.Side(false, () -> true));
        this.player = new TestPlayer();
    }

    @AfterEach
    void resetSide() {
        MainThread.setSide(null);
    }

    private boolean isMet(String id, String... values) {
        return ConditionInstance.of(id, values).isMet(ConditionContext.of(this.player));
    }

    /**
     * Checks that the condition only is met after the change.
     */
    private void assertMetAfter(String id, Consumer<TestPlayer> change) {
        assertFalse(this.isMet(id), id);
        change.accept(this.player);
        assertTrue(this.isMet(id), id);
        this.createPlayer();
    }

    @Test
    void simpleConditionsReadTheRightState() {
        this.assertMetAfter("is_player_running", player -> player.setSprinting(true));
        this.assertMetAfter("is_player_sneaking", player -> player.setPose(Pose.CROUCHING));
        this.assertMetAfter("is_player_swimming", player -> player.setSwimming(true));
        this.assertMetAfter("is_player_flying_with_elytra", Player::startFallFlying);
        this.assertMetAfter("is_player_in_powder_snow", player -> player.isInPowderSnow = true);
        this.assertMetAfter("was_player_in_powder_snow", player -> player.wasInPowderSnow = true);
        this.assertMetAfter("is_player_fully_frozen", player -> player.setTicksFrozen(player.getTicksRequiredToFreeze()));
        this.assertMetAfter("is_player_withered", player -> player.forceAddEffect(new MobEffectInstance(MobEffects.WITHER, 20), null));
        this.assertMetAfter("is_player_poisoned", player -> player.forceAddEffect(new MobEffectInstance(MobEffects.POISON, 20), null));
        this.assertMetAfter("is_any_effect_active", player -> player.forceAddEffect(new MobEffectInstance(MobEffects.LUCK, 20), null));
        this.assertMetAfter("is_player_wearing_pumpkin", player -> player.setItemSlot(EquipmentSlot.HEAD, ItemStackUtils.createDisplayStack(Items.CARVED_PUMPKIN)));
        this.assertMetAfter("is_player_left_handed", player -> player.setMainArm(HumanoidArm.LEFT));
    }

    /** The own player of the client also says that it crouches while it glides, but servers don't. */
    @Test
    void holdingTheSneakKeyIsNotEnoughForSneaking() {
        for (Pose pose : Pose.values()) {
            this.player.setPose(pose);
            this.player.crouching = true;
            assertEquals(pose == Pose.CROUCHING, this.isMet("is_player_sneaking"), pose.name());
        }
        this.player.setPose(Pose.CROUCHING);
        this.player.startRiding(createHorse(true), true, false);
        // Riding can change the pose
        this.player.setPose(Pose.CROUCHING);
        assertFalse(this.isMet("is_player_sneaking"));
    }

    @Test
    void conditionsAreNotMetWithoutAPlayerButNegatedOnesAre() {
        assertFalse(ConditionInstance.of("is_player_running").isMet());
        assertTrue(ConditionInstance.of("is_player_running").negate().isMet());
        assertFalse(ConditionInstance.of("has_player_permission_level", "level", "0").isMet());
    }

    @Test
    void onlyJumpsAndFallsCountAsJumping() {
        assertTrue(this.isMet("is_player_jumping"));
        this.assertNotJumping(player -> player.onGround = true);
        this.assertNotJumping(player -> player.getAbilities().flying = true);
        this.assertNotJumping(Player::startFallFlying);
        this.assertNotJumping(player -> player.setPose(Pose.SWIMMING));
        this.assertNotJumping(player -> player.inFluid = true);
        this.assertNotJumping(player -> player.climbing = true);
        this.assertNotJumping(player -> player.startRiding(createHorse(false), true, false));
    }

    private void assertNotJumping(Consumer<TestPlayer> change) {
        change.accept(this.player);
        assertFalse(this.isMet("is_player_jumping"));
        this.createPlayer();
    }

    @ParameterizedTest
    @CsvSource({"CREATIVE, true, true", "CREATIVE, false, false", "SURVIVAL, true, true", "SPECTATOR, true, false"})
    void spectatorsAreNotCreativeFlying(GameType gameMode, boolean flying, boolean expected) {
        this.player.gameMode = gameMode;
        this.player.getAbilities().flying = flying;
        assertEquals(expected, this.isMet("is_player_creative_flying"));
    }

    @Test
    void ridingAlsoCountsWithoutSteering() {
        assertFalse(this.isMet("is_player_riding_entity"));
        // Nobody can steer a horse without a saddle
        this.player.startRiding(createHorse(false), true, false);
        assertNull(this.player.getControlledVehicle());
        assertTrue(this.isMet("is_player_riding_entity"));
        assertTrue(this.isMet("is_player_riding_entity_with_health"));
        assertFalse(this.isMet("is_player_riding_jumpable_entity"));
    }

    @Test
    void horsesWithASaddleCanJump() {
        this.player.startRiding(createHorse(true), true, false);
        assertTrue(this.isMet("is_player_riding_jumpable_entity"));
    }

    @Test
    void boatsHaveNoHealthAndCannotJump() {
        this.player.startRiding(new Boat(EntityTypes.OAK_BOAT, createLevel(), () -> Items.OAK_BOAT), true, false);
        assertTrue(this.isMet("is_player_riding_entity"));
        assertFalse(this.isMet("is_player_riding_entity_with_health"));
        assertFalse(this.isMet("is_player_riding_jumpable_entity"));
    }

    @ParameterizedTest
    @CsvSource(value = {"minecraft:speed, true", "speed, true", "' minecraft:speed ', true", "minecraft:poison, false", "othermod:speed, false", "'not an id', false", "'', false", "null, true"}, nullValues = "null")
    void effectsGetFoundByTheirId(String effect, boolean expected) {
        String[] values = (effect != null) ? new String[] {"effect", effect} : new String[0];
        assertFalse(this.isMet("is_effect_active", values));
        this.player.forceAddEffect(new MobEffectInstance(MobEffects.LUCK, 20), null);
        this.player.forceAddEffect(new MobEffectInstance(MobEffects.SPEED, 20), null);
        assertEquals(expected, this.isMet("is_effect_active", values));
    }

    @ParameterizedTest
    @CsvSource({"0, true", "0.0, true", "' 38 ', true", "40, true", "1, false", "0.5, false", "-1, false", "43, false", "99999999999, false", "abc, false", "'', false"})
    void filledSlotsGetFoundByTheirNumber(String slot, boolean expected) {
        this.player.getInventory().setItem(0, ItemStackUtils.createDisplayStack(Items.STONE));
        this.player.getInventory().setItem(38, ItemStackUtils.createDisplayStack(Items.IRON_CHESTPLATE));
        this.player.getInventory().setItem(40, ItemStackUtils.createDisplayStack(Items.SHIELD));
        assertEquals(expected, this.isMet("is_inventory_slot_filled", "slot", slot));
    }

    @ParameterizedTest
    @CsvSource({"4, true", "4.0, true", "0, false", "4.5, false", "-1, false", "abc, false"})
    void onlyTheSelectedHotbarSlotCounts(String slot, boolean expected) {
        this.player.getInventory().setSelectedSlot(4);
        assertEquals(expected, this.isMet("is_hotbar_slot_selected", "slot", slot));
    }

    /** Clients always have the item from the hand of other players in the first slot, no matter where it really is. */
    @Test
    void clientsOnlyKnowTheEquipmentOfOtherPlayers() {
        for (int slot : new int[]{0, 38, 40}) this.player.getInventory().setItem(slot, ItemStackUtils.createDisplayStack(Items.STONE));
        this.player.remote = true;
        assertFalse(this.isMet("is_inventory_slot_filled", "slot", "0"));
        assertTrue(this.isMet("is_inventory_slot_filled", "slot", "38"));
        assertTrue(this.isMet("is_inventory_slot_filled", "slot", "40"));
        assertFalse(this.isMet("is_hotbar_slot_selected", "slot", "0"));
    }

    @Test
    void invalidSlotsAreNeverTheFirstOne() {
        assertTrue(this.isMet("is_hotbar_slot_selected"));
        assertFalse(this.isMet("is_hotbar_slot_selected", "slot", "abc"));
        assertFalse(this.isMet("is_hotbar_slot_selected", "slot", ""));
    }

    @ParameterizedTest
    @CsvSource({"SPECTATOR, spectator, true", "SPECTATOR, ' Spectator ', true", "SPECTATOR, creative, false", "CREATIVE, unknown, false", "CREATIVE, '', false", ", creative, false"})
    void gameModesGetFoundByTheirName(GameType gameMode, String value, boolean expected) {
        this.player.gameMode = gameMode;
        assertEquals(expected, this.isMet("is_game_mode", "game_mode", value));
    }

    @Test
    void higherPermissionLevelsIncludeTheLowerOnes() {
        assertTrue(this.isMet("has_player_permission_level", "level", "0"));
        assertFalse(this.isMet("has_player_permission_level", "level", "1"));
        this.player.permissions = LevelBasedPermissionSet.ADMIN;
        for (String level : new String[] {"0", "1", "2", "3", "3.0"}) assertTrue(this.isMet("has_player_permission_level", "level", level), level);
        for (String level : new String[] {"4", "5", "-1", "abc", ""}) assertFalse(this.isMet("has_player_permission_level", "level", level), level);
        this.player.permissions = LevelBasedPermissionSet.OWNER;
        assertTrue(this.isMet("has_player_permission_level", "level", "4"));
        assertFalse(this.isMet("has_player_permission_level", "level", "5"));
    }

    private static Level createLevel() {
        return TestInstances.allocate(ClientLevel.class);
    }

    private static Horse createHorse(boolean saddled) {
        Horse horse = new Horse(EntityTypes.HORSE, createLevel());
        if (saddled) {
            ItemStack saddle = ItemStackUtils.createDisplayStack(Items.SADDLE);
            // The normal one only fits to entities with a tag, and there are no tags without a world
            saddle.set(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.SADDLE).build());
            horse.setItemSlot(EquipmentSlot.SADDLE, saddle);
        }
        return horse;
    }

    /**
     * The level of a client. Normal ones without constructor say that they belong to a server.
     */
    private static final class RemoteLevel extends ClientLevel {

        private RemoteLevel() {
            super(null, null, null, null, 0, 0, null, 0);
        }

        @Override
        public boolean isClientSide() {
            return true;
        }

    }

    /**
     * A real player with real synced data. Only overrides what needs the blocks of a real world, or a real client or server.
     */
    private static final class TestPlayer extends Player {

        private GameType gameMode = GameType.SURVIVAL;
        private PermissionSet permissions = PermissionSet.NO_PERMISSIONS;
        private boolean onGround = false;
        private boolean inFluid = false;
        private boolean climbing = false;
        private boolean crouching = false;
        /** If it's another player on the client. */
        private boolean remote = false;

        private TestPlayer() {
            super(createLevel(), new GameProfile(UUID.randomUUID(), "Test"));
        }

        @Override
        public Level level() {
            return this.remote ? TestInstances.allocate(RemoteLevel.class) : super.level();
        }

        @Override
        public boolean isCrouching() {
            return this.crouching || super.isCrouching();
        }

        @Override
        public GameType gameMode() {
            return this.gameMode;
        }

        @Override
        public PermissionSet permissions() {
            return this.permissions;
        }

        @Override
        public boolean onGround() {
            return this.onGround;
        }

        @Override
        public boolean isInLiquid() {
            return this.inFluid;
        }

        @Override
        public boolean onClimbable() {
            return this.climbing;
        }

        @Override
        public ResolvableProfile getProfile() {
            return ResolvableProfile.createResolved(this.getGameProfile());
        }

    }

}
