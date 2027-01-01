package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.item.ItemStackUtils;
import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.testing.TestInstances;
import de.keksuccino.persephone.testing.TestLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

class BlockEventsTest {

    private static final BlockPos POS = new BlockPos(120, -5, 7);

    private final List<String> log = new ArrayList<>();
    private final List<EventType.Listener> listeners = new ArrayList<>();
    private FakeBlockWorld world;

    @BeforeEach
    void joinWorld() {
        this.world = FakeBlockWorld.join();
        this.listeners.add(BlockEvents.BROKEN.listen(data -> this.log.add("broken " + name(data.state()))));
        this.listeners.add(BlockEvents.PLACED.listen(data -> this.log.add("placed " + name(data.state()) + " in " + name(data.previousState()))));
        this.listeners.add(BlockEvents.INTERACTED.listen(data -> this.log.add("used " + name(data.state()))));
        this.listeners.add(BlockEvents.STEPPED_ON.listen(data -> this.log.add("stepped on " + name(data.state()))));
    }

    @AfterEach
    void closeGame() {
        this.listeners.forEach(EventType.Listener::remove);
        FakeBlockWorld.closeGame();
    }

    private static String name(BlockState state) {
        return state.typeHolder().unwrapKey().orElseThrow().identifier().getPath();
    }

    private static BlockState block(Block block) {
        return block.defaultBlockState();
    }

    private void assertLog(String... entries) {
        FakeBlockWorld.tick();
        assertEquals(List.of(entries), this.log);
        this.log.clear();
    }

    /** What the server does if it accepts everything. */
    private void accept(BlockState state) {
        this.world.sendBlock(POS, state);
        this.world.finish(POS, state);
    }

    // ---------------------------------------- Breaking ----------------------------------------

    @Test
    void blocksAreBrokenWhenTheServerConfirmsIt() {
        this.world.level.blocks.put(POS, block(Blocks.ICE));
        this.world.breakBlock(POS);
        this.assertLog();

        this.world.sendBlock(POS.above(), block(Blocks.WATER));
        this.assertLog();
        // It doesn't have to be air
        this.accept(block(Blocks.WATER));
        this.assertLog("broken ice");
        this.world.sendBlock(POS, block(Blocks.ICE));
        this.world.sendBlock(POS, block(Blocks.AIR));
        this.assertLog();
    }

    @Test
    void rejectedBlocksAreNeverBroken() {
        BlockState door = block(Blocks.OAK_DOOR);
        this.world.level.blocks.put(POS, door);
        this.world.breakBlock(POS);
        this.accept(door);
        // Opening it is something else
        this.world.sendBlock(POS, door.setValue(DoorBlock.OPEN, true));
        this.assertLog();

        // Without an own answer for the block, like in the spawn protection
        this.world.breakBlock(POS);
        this.world.finish(POS, door);
        this.assertLog();
    }

    @Test
    void blocksOnlyBreakOnceIfTheServerRejectedItBefore() {
        this.world.level.blocks.put(POS, block(Blocks.STONE));
        this.world.breakBlock(POS);
        this.accept(block(Blocks.STONE));
        this.world.breakBlock(POS);
        this.accept(block(Blocks.AIR));
        this.assertLog("broken stone");
    }

    @Test
    void serverCanNeedLongerForBreakingABlock() {
        this.world.level.blocks.put(POS, block(Blocks.OBSIDIAN));
        this.world.breakBlock(POS);
        this.world.finish(POS, block(Blocks.OBSIDIAN));
        this.world.level.time += PredictedBlockChanges.LATE_TICKS;
        this.world.sendBlock(POS, block(Blocks.AIR));
        this.assertLog("broken obsidian");

        this.world.breakBlock(POS);
        this.world.finish(POS, block(Blocks.OBSIDIAN));
        this.world.level.time += PredictedBlockChanges.LATE_TICKS + 1;
        this.world.sendBlock(POS, block(Blocks.AIR));
        this.assertLog();
    }

    @Test
    void oneOfMultipleTurtleEggsCounts() {
        BlockState eggs = block(Blocks.TURTLE_EGG).setValue(TurtleEggBlock.EGGS, 3);
        this.world.level.blocks.put(POS, eggs);
        this.world.breakBlock(POS);
        this.accept(eggs.setValue(TurtleEggBlock.EGGS, 2));
        this.assertLog("broken turtle_egg");
    }

    @Test
    void brokenBlocksKnowTheItemFromThatMoment() {
        List<String> variables = new ArrayList<>();
        this.listeners.add(EventTrigger.of(BlockEvents.BROKEN).listen(context -> {
            LocalVariables values = context.getVariables();
            variables.add(String.join(" ", values.get("block_key"), values.get("block_pos_x"), values.get("block_pos_y"), values.get("block_pos_z"), "[" + values.get("broke_with_item_key") + "]"));
        }));
        ItemStack pickaxe = ItemStackUtils.createDisplayStack(Items.DIAMOND_PICKAXE);
        this.world.level.blocks.put(POS, block(Blocks.STONE));
        this.world.player.item = pickaxe;
        this.world.breakBlock(POS);
        pickaxe.setCount(0);
        this.accept(block(Blocks.AIR));
        FakeBlockWorld.tick();

        this.world.level.blocks.put(POS, block(Blocks.DIRT));
        this.world.breakBlock(POS);
        this.accept(block(Blocks.AIR));
        FakeBlockWorld.tick();
        assertEquals(List.of("minecraft:stone 120 -5 7 [minecraft:diamond_pickaxe]", "minecraft:dirt 120 -5 7 []"), variables);
    }

    @Test
    void oldWorldsDontConfirmAnything() {
        this.world.level.blocks.put(POS, block(Blocks.STONE));
        this.world.breakBlock(POS);
        FakeBlockWorld.FakeLevel oldLevel = this.world.level;
        FakeBlockWorld.FakeLevel newLevel = TestInstances.allocate(FakeBlockWorld.FakeLevel.class);
        BlockActions.onServerBlock(newLevel, POS, block(Blocks.AIR));
        this.assertLog();
        BlockActions.onServerBlock(oldLevel, POS, block(Blocks.AIR));
        this.assertLog("broken stone");
    }

    // ---------------------------------------- Placing ----------------------------------------

    @Test
    void placedBlocksLookLikeOnTheServer() {
        List<BlockState> states = new ArrayList<>();
        this.listeners.add(BlockEvents.PLACED.listen(data -> states.add(data.state())));
        BlockState stairs = block(Blocks.OAK_STAIRS);
        this.world.level.blocks.put(POS, block(Blocks.SHORT_GRASS));
        this.world.placeBlock(POS, stairs);
        this.assertLog();
        BlockState serverStairs = stairs.cycle(StairBlock.FACING);
        this.accept(serverStairs);
        this.assertLog("placed oak_stairs in short_grass");
        assertEquals(List.of(serverStairs), states);
    }

    @Test
    void rejectedBlocksAreNeverPlaced() {
        this.world.placeBlock(POS, block(Blocks.DIRT));
        this.accept(block(Blocks.AIR));
        this.assertLog();
        // Somebody else
        this.world.sendBlock(POS, block(Blocks.STONE));
        this.assertLog();

        // The client already knows that this one doesn't work
        this.world.placeBlock(this.world.player, POS.above(), block(Blocks.DIRT), false);
        this.world.sendBlock(POS.above(), block(Blocks.DIRT));
        this.assertLog();
    }

    @Test
    void blocksThatTurnIntoAnotherOneCount() {
        this.world.level.blocks.put(POS, block(Blocks.WATER));
        this.world.placeBlock(POS, block(Blocks.SPONGE));
        this.accept(block(Blocks.WET_SPONGE));
        this.assertLog("placed sponge in water");
    }

    /** With a slow connection, the player can do more than one thing before the server answers. */
    @Test
    void everyLayerNeedsItsOwnConfirmation() {
        BlockState[] layers = new BlockState[4];
        for (int i = 1; i < 4; i++) layers[i] = block(Blocks.SNOW).setValue(SnowLayerBlock.LAYERS, i);
        for (int i = 1; i < 4; i++) this.world.placeBlock(POS, layers[i]);
        this.world.sendBlock(POS, layers[1]);
        this.assertLog("placed snow in air");
        this.world.sendBlock(POS, layers[2]);
        this.world.sendBlock(POS, layers[2]);
        this.world.finish(POS, layers[2]);
        this.assertLog("placed snow in snow");
    }

    @Test
    void multipleChangesOfTheSameBlockStayInOrder() {
        this.world.level.blocks.put(POS, block(Blocks.STONE));
        this.world.breakBlock(POS);
        this.world.placeBlock(POS, block(Blocks.DIRT));
        // The server only sends the last one if both happen in the same tick
        this.accept(block(Blocks.DIRT));
        this.assertLog("broken stone", "placed dirt in air");
    }

    @Test
    void blocksThatNeverGotPlacedCantGetBroken() {
        this.world.placeBlock(POS, block(Blocks.DIRT));
        this.world.breakBlock(POS);
        this.accept(block(Blocks.AIR));
        this.assertLog();
    }

    @Test
    void otherPlayersDontPlaceBlocks() {
        this.world.placeBlock(TestLevel.create().addPlayer(Vec3.ZERO), POS, block(Blocks.DIRT), true);
        this.world.placeBlock(null, POS, block(Blocks.DIRT), true);
        this.accept(block(Blocks.DIRT));
        this.assertLog();
    }

    // ---------------------------------------- Interacting ----------------------------------------

    @Test
    void onlySuccessfulClicksCountAndHaveTheBlockFromBefore() {
        this.world.level.blocks.put(POS, block(Blocks.DIRT));
        this.world.useBlock(POS, InteractionResult.PASS, () -> {});
        this.world.useBlock(POS, InteractionResult.FAIL, () -> {});
        this.assertLog();
        this.world.useBlock(POS, InteractionResult.SUCCESS, () -> this.world.level.blocks.put(POS, block(Blocks.FARMLAND)));
        // Minecraft still needs the player and the world at this point
        assertEquals(List.of(), this.log);
        this.assertLog("used dirt");
    }

    @Test
    void placingABlockIsNoInteractionWithTheOneNextToIt() {
        this.world.level.blocks.put(POS.below(), block(Blocks.CHEST));
        this.world.useBlock(POS.below(), InteractionResult.SUCCESS, () -> this.world.placeBlock(POS, block(Blocks.HOPPER)));
        this.accept(block(Blocks.HOPPER));
        this.assertLog("placed hopper in air");
        this.world.useBlock(POS.below(), InteractionResult.SUCCESS, () -> {});
        this.assertLog("used chest");
    }

    @Test
    void eatingWhileLookingAtABlockIsNoInteraction() {
        this.world.level.blocks.put(POS, block(Blocks.STONE));
        this.world.useBlock(POS, InteractionResult.CONSUME, () -> this.world.player.usedItem = ItemStackUtils.createDisplayStack(Items.CARROT));
        this.assertLog();
        this.world.useBlock(POS, InteractionResult.CONSUME, () -> this.world.player.usedItem = ItemStackUtils.createDisplayStack(Items.BRUSH));
        this.assertLog("used stone");
    }

    @Test
    void spectatorsOnlyInteractWithBlocksThatReactToThem() {
        this.world.player.gameMode = GameType.SPECTATOR;
        this.world.level.blocks.put(POS, block(Blocks.STONE));
        this.world.useBlock(POS, InteractionResult.CONSUME, () -> {});
        this.assertLog();
        this.world.level.blocks.put(POS, block(Blocks.CRAFTING_TABLE));
        this.world.useBlock(POS, InteractionResult.CONSUME, () -> {});
        this.assertLog("used crafting_table");
    }

    @Test
    void nothingHappensAfterAListenerLeftTheWorld() {
        this.listeners.add(BlockEvents.INTERACTED.listen(data -> FakeBlockWorld.leave()));
        this.world.level.blocks.put(POS, block(Blocks.CHEST));
        this.world.useBlock(POS, InteractionResult.SUCCESS, () -> {});
        this.world.useBlock(POS, InteractionResult.SUCCESS, () -> {});
        this.assertLog("used chest");
    }

    // ---------------------------------------- Stepping ----------------------------------------

    private void standOn(BlockPos pos) {
        this.world.player.mainSupportingBlockPos = Optional.ofNullable(pos);
    }

    @Test
    void steppingAndLandingOnBlocksCounts() {
        this.world.level.blocks.put(POS, block(Blocks.STONE));
        this.world.level.blocks.put(POS.east(), block(Blocks.DIRT));
        this.standOn(POS);
        this.assertLog();
        this.assertLog();
        this.standOn(POS.east());
        this.assertLog("stepped on dirt");
        // If only the block changes, the player didn't move
        this.world.level.blocks.put(POS.east(), block(Blocks.DIRT_PATH));
        this.assertLog();
        this.standOn(null);
        this.assertLog();
        this.standOn(POS.east());
        this.assertLog("stepped on dirt_path");
    }

    @Test
    void ridingIsNotStepping() {
        this.world.level.blocks.put(POS, block(Blocks.STONE));
        this.world.level.blocks.put(POS.east(), block(Blocks.DIRT));
        this.standOn(POS);
        this.assertLog();
        this.world.player.passenger = true;
        this.standOn(POS.east());
        this.assertLog();
        this.world.player.passenger = false;
        this.assertLog("stepped on dirt");
    }

}
