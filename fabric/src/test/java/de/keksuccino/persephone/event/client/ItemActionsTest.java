package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.item.ItemStackUtils;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When the events about items happen, and with which data.
 */
class ItemActionsTest {

    private static final BlockPos POS = new BlockPos(1, 2, 3);

    private final FakeBlockWorld world = FakeBlockWorld.join();
    private final List<EventType.Listener> listeners = new ArrayList<>();
    private TestPlayer player;

    @BeforeEach
    void createPlayer() {
        this.player = TestInstances.allocate(TestPlayer.class);
        this.player.level = this.world.level;
        this.player.gameMode = GameType.SURVIVAL;
        this.player.items = new EnumMap<>(EquipmentSlot.class);
        this.player.pos = new Vec3(10.0D, 64.0D, 10.0D);
    }

    @AfterEach
    void leave() {
        this.listeners.forEach(EventType.Listener::remove);
        FakeBlockWorld.closeGame();
    }

    private <T> List<T> collect(EventType<T> event) {
        List<T> events = new ArrayList<>();
        this.listeners.add(event.listen(events::add));
        return events;
    }

    private static ItemStack stack(Item item, int count) {
        return ItemStackUtils.createDisplayStack(item, count);
    }

    private static void assertStack(Item item, int count, ItemStack stack) {
        assertSame(item, stack.getItem());
        assertEquals(count, stack.getCount());
    }

    // ---------------------------------------- Picking Up and Dropping ----------------------------------------

    @Test
    void pickedUpItemsHaveTheAmountThatTheServerTells() {
        TestItemEntity entity = TestInstances.allocate(TestItemEntity.class);
        entity.item = stack(Items.STONE, 64);
        assertStack(Items.STONE, 10, ItemActions.getPickedUpItem(entity, 10));
        assertEquals(64, entity.item.getCount());
        assertTrue(ItemActions.getPickedUpItem(entity, 0).isEmpty());
        entity.item = ItemStack.EMPTY;
        assertTrue(ItemActions.getPickedUpItem(entity, 1).isEmpty());
    }

    @Test
    void arrowsAndTridentsGetPickedUpTooButNoExperience() {
        TestArrow arrow = TestInstances.allocate(TestArrow.class);
        arrow.item = stack(Items.ARROW, 1);
        arrow.color = -1;
        assertStack(Items.ARROW, 1, ItemActions.getPickedUpItem(arrow, 1));
        arrow.color = 0xFF0000;
        assertStack(Items.TIPPED_ARROW, 1, ItemActions.getPickedUpItem(arrow, 1));
        TestTrident trident = TestInstances.allocate(TestTrident.class);
        trident.item = stack(Items.TRIDENT, 1);
        assertStack(Items.TRIDENT, 1, ItemActions.getPickedUpItem(trident, 1));
        assertTrue(ItemActions.getPickedUpItem(TestInstances.allocate(ExperienceOrb.class), 1).isEmpty());
        assertTrue(ItemActions.getPickedUpItem(null, 1).isEmpty());
    }

    @Test
    void droppedItemsKeepTheirAmount() {
        List<ItemStack> events = this.collect(ItemEvents.DROPPED);
        ItemStack item = stack(Items.STONE, 12);
        ItemActions.onDropped(this.player, item);
        item.setCount(0);
        ItemActions.onDropped(this.player, ItemStack.EMPTY);
        assertTrue(events.isEmpty(), "Listeners have to wait, because the game still needs the player");
        FakeBlockWorld.tick();
        assertEquals(1, events.size());
        assertStack(Items.STONE, 12, events.getFirst());
    }

    @Test
    void spectatorsNeverDropOrUseItems() {
        List<ItemStack> dropped = this.collect(ItemEvents.DROPPED);
        List<ItemEvents.ItemUse> used = this.collect(ItemEvents.USED);
        this.player.gameMode = GameType.SPECTATOR;
        this.player.items.put(EquipmentSlot.MAINHAND, stack(Items.STICK, 1));
        ItemActions.onDropped(this.player, stack(Items.STONE, 1));
        assertSame(InteractionResult.CONSUME, ItemActions.useItemOnBlock(this.player, InteractionHand.MAIN_HAND, POS, () -> InteractionResult.CONSUME, () -> false));
        FakeBlockWorld.tick();
        assertTrue(dropped.isEmpty());
        assertTrue(used.isEmpty());
    }

    // ---------------------------------------- Consuming and Breaking ----------------------------------------

    @Test
    void onlyOneItemOfTheStackGetsConsumed() {
        List<ItemStack> events = this.collect(ItemEvents.CONSUMED);
        ItemStack item = stack(Items.APPLE, 5);
        ItemActions.onConsumed(item);
        item.shrink(5);
        FakeBlockWorld.tick();
        assertEquals(1, events.size());
        assertStack(Items.APPLE, 1, events.getFirst());
    }

    @Test
    void brokenItemsKnowTheirSlot() {
        List<ItemEvents.ItemBreak> events = this.collect(ItemEvents.BROKEN);
        // The same item in another slot must not get mixed up with the broken one
        this.player.items.put(EquipmentSlot.MAINHAND, stack(Items.SHIELD, 1));
        this.player.items.put(EquipmentSlot.OFFHAND, stack(Items.SHIELD, 1));
        ItemActions.onBroken(this.player, this.player.getItemBySlot(EquipmentSlot.OFFHAND));
        ItemActions.onBroken(this.player, this.player.getItemBySlot(EquipmentSlot.HEAD));
        FakeBlockWorld.tick();
        assertEquals(1, events.size());
        assertSame(EquipmentSlot.OFFHAND, events.getFirst().slot());
        assertStack(Items.SHIELD, 1, events.getFirst().item());
    }

    // ---------------------------------------- Using ----------------------------------------

    static Stream<InteractionResult> successfulUses() {
        return Stream.of(InteractionResult.SUCCESS, InteractionResult.SUCCESS_SERVER, InteractionResult.CONSUME);
    }

    static Stream<InteractionResult> failedUses() {
        return Stream.of(InteractionResult.FAIL, InteractionResult.PASS, InteractionResult.TRY_WITH_EMPTY_HAND, InteractionResult.SUCCESS.withoutItem());
    }

    @ParameterizedTest
    @MethodSource("successfulUses")
    void successfulUsesCount(InteractionResult result) {
        assertEquals(3, this.useEverywhere(result).size());
    }

    @ParameterizedTest
    @MethodSource("failedUses")
    void clicksWithoutSuccessOrWithoutTheItemDoNotCount(InteractionResult result) {
        assertTrue(this.useEverywhere(result).isEmpty());
    }

    private List<ItemEvents.ItemUse> useEverywhere(InteractionResult result) {
        List<ItemEvents.ItemUse> events = this.collect(ItemEvents.USED);
        this.player.items.put(EquipmentSlot.MAINHAND, stack(Items.STICK, 1));
        assertSame(result, ItemActions.useItem(this.player, InteractionHand.MAIN_HAND, () -> result));
        assertSame(result, ItemActions.useItemOnBlock(this.player, InteractionHand.MAIN_HAND, POS, () -> result, () -> false));
        assertSame(result, ItemActions.useItemOnEntity(this.player, InteractionHand.MAIN_HAND, this.player, () -> result));
        FakeBlockWorld.tick();
        return events;
    }

    @Test
    void emptyHandsUseNothing() {
        List<ItemEvents.ItemUse> events = this.collect(ItemEvents.USED);
        this.player.items.put(EquipmentSlot.OFFHAND, stack(Items.STICK, 1));
        ItemActions.useItemOnBlock(this.player, InteractionHand.MAIN_HAND, POS, () -> InteractionResult.SUCCESS, () -> false);
        FakeBlockWorld.tick();
        assertTrue(events.isEmpty());
    }

    @Test
    void usesOnBlocksHaveTheItemAndTheBlockFromBeforeTheClick() {
        List<ItemEvents.ItemUse> events = this.collect(ItemEvents.USED);
        ItemStack item = stack(Items.FIRE_CHARGE, 1);
        this.player.items.put(EquipmentSlot.OFFHAND, item);
        this.world.level.blocks.put(POS, Blocks.TNT.defaultBlockState());
        ItemActions.useItemOnBlock(this.player, InteractionHand.OFF_HAND, POS, () -> {
            item.shrink(1);
            this.world.level.blocks.put(POS, Blocks.AIR.defaultBlockState());
            return InteractionResult.SUCCESS;
        }, () -> false);
        FakeBlockWorld.tick();
        ItemEvents.ItemUse use = events.getFirst();
        assertStack(Items.FIRE_CHARGE, 1, use.item());
        assertSame(InteractionHand.OFF_HAND, use.hand());
        assertSame(ItemEvents.UseTarget.BLOCK, use.target());
        assertEquals(POS, use.blockPos());
        assertSame(Blocks.TNT.defaultBlockState(), use.blockState());
        assertNull(use.entity());
    }

    /** Like a door that opens while the player holds a torch. */
    @Test
    void blocksThatIgnoreTheItemDoNotCount() {
        List<ItemEvents.ItemUse> events = this.collect(ItemEvents.USED);
        this.player.items.put(EquipmentSlot.MAINHAND, stack(Items.TORCH, 1));
        boolean[] ignored = {false};
        ItemActions.useItemOnBlock(this.player, InteractionHand.MAIN_HAND, POS, () -> {
            ignored[0] = true;
            return InteractionResult.SUCCESS;
        }, () -> ignored[0]);
        FakeBlockWorld.tick();
        assertTrue(events.isEmpty());
    }

    @Test
    void signsOnlyUseItemsThatChangeThem() {
        assertTrue(ItemActions.isSignIgnoringItem(Blocks.OAK_SIGN.defaultBlockState(), stack(Items.TORCH, 1)));
        assertTrue(ItemActions.isSignIgnoringItem(Blocks.OAK_HANGING_SIGN.defaultBlockState(), stack(Items.TORCH, 1)));
        assertFalse(ItemActions.isSignIgnoringItem(Blocks.OAK_SIGN.defaultBlockState(), stack(Items.HONEYCOMB, 1)));
        assertFalse(ItemActions.isSignIgnoringItem(Blocks.JUKEBOX.defaultBlockState(), stack(Items.TORCH, 1)));
    }

    @Test
    void usesOnEntitiesHaveThePositionFromBeforeTheClick() {
        List<ItemEvents.ItemUse> events = this.collect(ItemEvents.USED);
        this.player.items.put(EquipmentSlot.MAINHAND, stack(Items.LEAD, 1));
        TestItemEntity entity = TestInstances.allocate(TestItemEntity.class);
        entity.pos = new Vec3(1.5D, 2.0D, 3.0D);
        ItemActions.useItemOnEntity(this.player, InteractionHand.MAIN_HAND, entity, () -> {
            entity.pos = Vec3.ZERO;
            return InteractionResult.SUCCESS;
        });
        FakeBlockWorld.tick();
        ItemEvents.ItemUse use = events.getFirst();
        assertSame(ItemEvents.UseTarget.ENTITY, use.target());
        assertSame(entity, use.entity());
        assertEquals(new Vec3(1.5D, 2.0D, 3.0D), use.entityPosition());
        assertNull(use.blockPos());
    }

    /** Eating takes some time, throwing a snowball doesn't. */
    @Test
    void itemsThatThePlayerKeepsUsingAreUsedOnThemselves() {
        List<ItemEvents.ItemUse> events = this.collect(ItemEvents.USED);
        this.player.items.put(EquipmentSlot.MAINHAND, stack(Items.APPLE, 1));
        ItemActions.useItem(this.player, InteractionHand.MAIN_HAND, () -> InteractionResult.SUCCESS);
        ItemActions.useItem(this.player, InteractionHand.MAIN_HAND, () -> {
            this.player.startUsing(EquipmentSlot.MAINHAND, 32);
            return InteractionResult.CONSUME;
        });
        FakeBlockWorld.tick();
        assertEquals(List.of(ItemEvents.UseTarget.NONE, ItemEvents.UseTarget.SELF), events.stream().map(ItemEvents.ItemUse::target).toList());
        assertNull(events.getFirst().entity());
        assertSame(this.player, events.getLast().entity());
        assertEquals(this.player.pos, events.getLast().entityPosition());
    }

    /** The player can also use these on a block, but if that doesn't work, they start to eat. */
    @Test
    void foodThatIsABlockGetsEatenIfThePlayerCantPlaceIt() {
        List<ItemEvents.ItemUse> events = this.collect(ItemEvents.USED);
        this.player.items.put(EquipmentSlot.MAINHAND, stack(Items.CARROT, 1));
        ItemActions.useItemOnBlock(this.player, InteractionHand.MAIN_HAND, POS, () -> InteractionResult.SUCCESS, () -> false);
        ItemActions.useItemOnBlock(this.player, InteractionHand.MAIN_HAND, POS, () -> {
            this.player.startUsing(EquipmentSlot.MAINHAND, 32);
            return InteractionResult.CONSUME;
        }, () -> false);
        // Takes time too, but it's really about the block
        this.player.items.put(EquipmentSlot.MAINHAND, stack(Items.BRUSH, 1));
        ItemActions.useItemOnBlock(this.player, InteractionHand.MAIN_HAND, POS, () -> {
            this.player.startUsing(EquipmentSlot.MAINHAND, 200);
            return InteractionResult.CONSUME;
        }, () -> false);
        FakeBlockWorld.tick();
        assertEquals(List.of(ItemEvents.UseTarget.BLOCK, ItemEvents.UseTarget.SELF, ItemEvents.UseTarget.BLOCK), events.stream().map(ItemEvents.ItemUse::target).toList());
        assertNull(events.get(1).blockPos());
        assertSame(this.player, events.get(1).entity());
    }

    @Test
    void eyesOfEnderAreDoneRightAway() {
        List<ItemEvents.ItemUse> events = this.collect(ItemEvents.USED);
        this.player.items.put(EquipmentSlot.MAINHAND, stack(Items.ENDER_EYE, 1));
        ItemActions.useItem(this.player, InteractionHand.MAIN_HAND, () -> {
            this.player.startUsing(EquipmentSlot.MAINHAND, 0);
            return InteractionResult.SUCCESS_SERVER;
        });
        FakeBlockWorld.tick();
        assertSame(ItemEvents.UseTarget.NONE, events.getFirst().target());
    }

    private static final class TestPlayer extends LocalPlayer {

        private Level level;
        private GameType gameMode;
        private Map<EquipmentSlot, ItemStack> items;
        private Vec3 pos;
        private ItemStack usedItem;
        private int remainingTicks;

        private TestPlayer() {
            super(null, null, null, null, null, null, false, null, null);
        }

        @Override
        public Level level() {
            return this.level;
        }

        @Override
        public GameType gameMode() {
            return this.gameMode;
        }

        @Override
        public ItemStack getItemBySlot(EquipmentSlot slot) {
            return this.items.getOrDefault(slot, ItemStack.EMPTY);
        }

        @Override
        public Vec3 position() {
            return this.pos;
        }

        /** What the game does for items that take time. An eye of ender takes 0 ticks. */
        private void startUsing(EquipmentSlot slot, int ticks) {
            this.usedItem = this.getItemBySlot(slot);
            this.remainingTicks = ticks;
        }

        @Override
        public boolean isUsingItem() {
            return this.usedItem != null;
        }

        @Override
        public ItemStack getUseItem() {
            return this.usedItem;
        }

        @Override
        public int getUseItemRemainingTicks() {
            return this.remainingTicks;
        }

    }

    private static final class TestItemEntity extends ItemEntity {

        private ItemStack item;
        private Vec3 pos;

        private TestItemEntity() {
            super(null, null);
        }

        @Override
        public ItemStack getItem() {
            return this.item;
        }

        @Override
        public Vec3 position() {
            return this.pos;
        }

    }

    private static final class TestArrow extends Arrow {

        private ItemStack item;
        private int color;

        private TestArrow() {
            super(null, null);
        }

        @Override
        public ItemStack getPickupItemStackOrigin() {
            return this.item;
        }

        @Override
        public int getColor() {
            return this.color;
        }

    }

    private static final class TestTrident extends ThrownTrident {

        private ItemStack item;

        private TestTrident() {
            super(null, null);
        }

        @Override
        public ItemStack getPickupItemStackOrigin() {
            return this.item;
        }

    }

}
