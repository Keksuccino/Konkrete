package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventContext;
import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.player.LookTargetTracker.LookedBlock;
import de.keksuccino.persephone.player.LookTargetTracker.LookedEntity;
import de.keksuccino.persephone.player.TestEntities;
import de.keksuccino.persephone.player.VisibleEntityTracker.SeenEntity;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SightEventsTest {

    /** Also creates the registries of the game, so it has to come first. */
    private final TestEntities entities = new TestEntities();
    private final LookedBlock stone = block(0, Blocks.STONE.defaultBlockState(), 2.0D);
    private final LookedBlock dirt = block(1, Blocks.DIRT.defaultBlockState(), 2.0D);
    private final Entity entity = this.entities.createArmorStand(1.5D, 64.0D, -2.0D);
    private final LookedEntity lookedEntity = new LookedEntity(this.entity, this.entity.position(), 3.25D);
    private final List<EventType.Listener> listeners = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private Object session = new Object();
    private final SightEvents.LookWatcher watcher = new SightEvents.LookWatcher(() -> this.session);

    @AfterEach
    void removeListeners() {
        this.listeners.forEach(EventType.Listener::remove);
    }

    private static LookedBlock block(int x, BlockState state, double distance) {
        return new LookedBlock(new BlockPos(x, 64, -3), state, Level.OVERWORLD, distance);
    }

    private void listenToAll() {
        for (EventType<?> event : List.of(SightEvents.STARTED_LOOKING_AT_BLOCK, SightEvents.STOPPED_LOOKING_AT_BLOCK, SightEvents.STARTED_LOOKING_AT_ENTITY, SightEvents.STOPPED_LOOKING_AT_ENTITY, SightEvents.ENTITY_ENTERED_SIGHT, SightEvents.ENTITY_LEFT_SIGHT)) {
            this.listeners.add(event.listen(data -> this.log.add(event.getIdentifier())));
        }
    }

    private void assertEvents(String... events) {
        assertEquals(List.of(events), this.log);
        this.log.clear();
    }

    // ---------------------------------------- Looking ----------------------------------------

    @Test
    void oldTargetsAlwaysEndBeforeNewOnesStart() {
        this.listenToAll();
        this.watcher.update(true, null, null);
        this.watcher.update(true, this.stone, null);
        this.assertEvents("started_looking_at_block");
        this.watcher.update(true, this.stone, null);
        this.assertEvents();
        this.watcher.update(true, this.dirt, null);
        this.assertEvents("stopped_looking_at_block", "started_looking_at_block");
        this.watcher.update(true, null, this.lookedEntity);
        this.assertEvents("stopped_looking_at_block", "started_looking_at_entity");
        this.watcher.update(true, this.stone, null);
        this.assertEvents("stopped_looking_at_entity", "started_looking_at_block");
        // Into the sky
        this.watcher.update(true, null, null);
        this.assertEvents("stopped_looking_at_block");
    }

    @Test
    void firstTargetIsNoChange() {
        this.listenToAll();
        // While the world loads, nobody knows it
        this.watcher.update(false, this.dirt, null);
        this.watcher.update(true, this.stone, null);
        this.assertEvents();
        this.watcher.update(true, null, null);
        this.assertEvents("stopped_looking_at_block");
    }

    @Test
    void blocksThatOnlyChangeTheirStateStayTheSame() {
        List<LookedBlock> stopped = new ArrayList<>();
        this.listenToAll();
        this.listeners.add(SightEvents.STOPPED_LOOKING_AT_BLOCK.listen(stopped::add));
        this.watcher.update(true, null, null);
        this.watcher.update(true, block(0, Blocks.OAK_DOOR.defaultBlockState(), 2.0D), null);
        LookedBlock open = block(0, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.OPEN, true), 1.5D);
        this.watcher.update(true, open, null);
        this.assertEvents("started_looking_at_block");

        this.watcher.update(true, this.stone, null);
        this.assertEvents("stopped_looking_at_block", "started_looking_at_block");
        assertEquals(List.of(open), stopped);
    }

    @Test
    void partsOfTheEnderDragonBelongTogether() {
        List<Entity> targets = new ArrayList<>();
        this.listenToAll();
        this.listeners.add(SightEvents.STARTED_LOOKING_AT_ENTITY.listen(target -> targets.add(target.entity())));
        EnderDragon dragon = new EnderDragon(EntityTypes.ENDER_DRAGON, this.entities.level);
        this.watcher.update(true, null, null);
        for (Entity part : dragon.getSubEntities()) this.watcher.update(true, null, new LookedEntity(part, part.position(), 3.0D));
        this.assertEvents("started_looking_at_entity");
        assertEquals(List.of(dragon), targets);
    }

    @Test
    void joiningAWorldStartsWithNothingAndLeavingItStopsNothing() {
        this.listenToAll();
        Object world = this.session;
        this.session = null;
        this.watcher.update(false, null, null);

        this.session = world;
        this.watcher.update(false, this.stone, null);
        this.assertEvents();
        this.watcher.update(true, this.stone, null);
        this.assertEvents("started_looking_at_block");

        this.session = null;
        this.watcher.update(false, null, null);
        this.assertEvents();

        // Another server with the same block
        this.session = new Object();
        this.watcher.update(true, this.stone, null);
        this.assertEvents("started_looking_at_block");
    }

    @Test
    void otherDimensionWaitsForTheLoadingScreen() {
        this.listenToAll();
        this.watcher.update(true, null, null);
        this.watcher.update(true, this.stone, null);
        this.log.clear();
        LookedBlock other = new LookedBlock(this.stone.pos(), this.stone.state(), Level.NETHER, 2.0D);
        this.watcher.update(false, null, null);
        this.watcher.update(false, other, null);
        this.assertEvents();
        this.watcher.update(true, other, null);
        this.assertEvents("stopped_looking_at_block", "started_looking_at_block");
    }

    @Test
    void nothingStartsAfterAListenerLeftTheWorld() {
        this.listenToAll();
        this.listeners.add(SightEvents.STOPPED_LOOKING_AT_BLOCK.listen(block -> this.session = null));
        this.watcher.update(true, this.stone, null);
        this.watcher.update(true, this.dirt, null);
        this.assertEvents("stopped_looking_at_block");
    }

    // ---------------------------------------- Seeing ----------------------------------------

    @Test
    void entitiesOnlyLeaveSightInTheSameWorld() {
        this.listenToAll();
        SeenEntity seen = new SeenEntity(this.entity, this.entity.position(), 2.5D);
        SightEvents.SightWatcher watcher = new SightEvents.SightWatcher(() -> this.session);
        watcher.onEntityLeft(seen);
        this.assertEvents("entity_left_sight");

        this.session = null;
        watcher.onEntityLeft(seen);
        // A listener could have left the world
        watcher.onEntityEntered(seen);
        // The tracker notices that in the next tick
        watcher.onEntityLeft(seen);
        this.assertEvents();

        this.session = new Object();
        watcher.onEntityEntered(seen);
        watcher.onEntityLeft(seen);
        this.assertEvents("entity_entered_sight", "entity_left_sight");
    }

    // ---------------------------------------- Variables ----------------------------------------

    private static String read(EventContext<?> context, String... variables) {
        List<String> values = new ArrayList<>();
        for (String variable : variables) values.add(context.getVariables().get(variable));
        return String.join(" ", values);
    }

    @Test
    void variablesHaveTheDataOfTheBlock() {
        List<EventContext<?>> contexts = new ArrayList<>();
        this.listeners.add(EventTrigger.of(SightEvents.STOPPED_LOOKING_AT_BLOCK).listen(contexts::add));
        SightEvents.STOPPED_LOOKING_AT_BLOCK.fire(this.stone);
        assertEquals("minecraft:stone 0 64 -3 2", read(contexts.getFirst(), "block_key", "block_pos_x", "block_pos_y", "block_pos_z", "distance_to_player"));
    }

    /** Setups can read them a long time later. */
    @Test
    void variablesOfEntitiesStayTheSameWhenTheEntityMoves() {
        List<EventContext<?>> contexts = new ArrayList<>();
        this.listeners.add(EventTrigger.of(SightEvents.STARTED_LOOKING_AT_ENTITY).listen(contexts::add));
        this.listeners.add(EventTrigger.of(SightEvents.ENTITY_LEFT_SIGHT).listen(contexts::add));
        SightEvents.STARTED_LOOKING_AT_ENTITY.fire(this.lookedEntity);
        SightEvents.ENTITY_LEFT_SIGHT.fire(new SeenEntity(this.entity, this.entity.position(), 2.5D));
        this.entity.setPos(new Vec3(100.0D, 0.0D, 100.0D));

        assertEquals(2, contexts.size());
        String uuid = this.entity.getUUID().toString();
        assertEquals("minecraft:armor_stand " + uuid + " 1.5 64 -2 3.25", read(contexts.getFirst(), "entity_key", "entity_uuid", "entity_pos_x", "entity_pos_y", "entity_pos_z", "distance_to_player"));
        assertEquals("minecraft:armor_stand " + uuid + " 1.5 64 -2 2.5", read(contexts.getLast(), "entity_key", "entity_uuid", "entity_pos_x", "entity_pos_y", "entity_pos_z", "distance_to_player"));
    }

    // ---------------------------------------- Main Thread ----------------------------------------

    @Test
    void trackersOnlyStartAndStopInTheMainThread() throws InterruptedException {
        // Everything that other tests left in there
        ClientExecutor.TICK_END.runTasks();
        List<String> calls = new ArrayList<>();
        Runnable[] stop = new Runnable[1];
        Thread thread = new Thread(() -> stop[0] = SightEvents.startInMainThread(() -> {
            calls.add("start " + Thread.currentThread().threadId());
            return () -> calls.add("stop " + Thread.currentThread().threadId());
        }));
        thread.start();
        thread.join();
        assertEquals(List.of(), calls);
        String mainThread = String.valueOf(Thread.currentThread().threadId());
        ClientExecutor.TICK_END.runTasks();
        assertEquals(List.of("start " + mainThread), calls);

        Thread stopThread = new Thread(stop[0]);
        stopThread.start();
        stopThread.join();
        assertEquals(1, calls.size());
        ClientExecutor.TICK_END.runTasks();
        assertEquals(List.of("start " + mainThread, "stop " + mainThread), calls);
    }

    @Test
    void trackersThatNobodyNeedsAnymoreNeverStart() {
        ClientExecutor.TICK_END.runTasks();
        List<String> calls = new ArrayList<>();
        SightEvents.startInMainThread(() -> {
            calls.add("start");
            return () -> calls.add("stop");
        }).run();
        ClientExecutor.TICK_END.runTasks();
        assertEquals(List.of(), calls);
    }

}
