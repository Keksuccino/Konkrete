package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlayerStateTest {

    private static Field minecraftInstance;
    private static Field playerConnection;

    private final List<String> log = new ArrayList<>();
    private Object previousMinecraft;
    private Minecraft minecraft;
    @Nullable
    private String value;
    private boolean state;

    @BeforeAll
    static void findFields() throws NoSuchFieldException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        minecraftInstance = Minecraft.class.getDeclaredField("instance");
        minecraftInstance.setAccessible(true);
        playerConnection = LocalPlayer.class.getDeclaredField("connection");
        playerConnection.setAccessible(true);
    }

    @BeforeEach
    void replaceMinecraft() throws IllegalAccessException {
        this.previousMinecraft = minecraftInstance.get(null);
        this.minecraft = TestInstances.allocate(Minecraft.class);
        minecraftInstance.set(null, this.minecraft);
    }

    @AfterEach
    void restoreMinecraft() throws IllegalAccessException {
        minecraftInstance.set(null, this.previousMinecraft);
    }

    private void joinWorld() throws IllegalAccessException {
        this.minecraft.player = TestInstances.allocate(LocalPlayer.class);
        playerConnection.set(this.minecraft.player, TestInstances.allocate(ClientPacketListener.class));
    }

    /** The game creates a new player for that, but the connection stays the same. */
    private void respawn() throws IllegalAccessException {
        Object connection = playerConnection.get(this.minecraft.player);
        this.minecraft.player = TestInstances.allocate(LocalPlayer.class);
        playerConnection.set(this.minecraft.player, connection);
    }

    private void tick(boolean state) {
        this.state = state;
        ClientHooks.TICK_END.run();
    }

    private void tick(@Nullable String value) {
        this.value = value;
        ClientHooks.TICK_END.run();
    }

    @NotNull
    private static EventType<String> createEvent(@NotNull EventType.Source<String> source) {
        return EventType.<String>builder("persephone_test_player_state", Availability.WORLD).source(source).build();
    }

    @NotNull
    private EventType.Listener listen(@NotNull EventType.Source<String> source) {
        return createEvent(source).listen(this.log::add);
    }

    @Test
    void changesHappenOncePerSession() throws IllegalAccessException {
        EventType.Listener listener = this.listen(PlayerState.changed(player -> this.value, (player, previous, current) -> current.equals("ignored") ? null : (previous + ">" + current)));
        this.tick("a");
        this.joinWorld();
        this.tick("a");
        this.respawn();
        this.tick("a");
        this.tick("ignored");
        this.tick("b");
        this.minecraft.player = null;
        this.tick("b");
        this.joinWorld();
        this.tick("b");
        listener.remove();
        this.tick("c");
        assertEquals(List.of("null>a", "ignored>b", "null>b"), this.log);
    }

    @Test
    void statesThatAlreadyExistWhenListeningStartsDontCount() throws IllegalAccessException {
        this.joinWorld();
        this.state = true;
        EventType.Listener started = this.listen(PlayerState.started(player -> this.state, player -> "started"));
        EventType.Listener stopped = this.listen(PlayerState.stopped(player -> this.state, player -> "stopped"));
        for (boolean state : new boolean[] {true, true, false, false, true}) this.tick(state);
        assertEquals(List.of("stopped", "started"), this.log);
        started.remove();
        stopped.remove();
    }

    @Test
    void newListenersCanReplaceOldOnesWithoutLosingAChange() throws IllegalAccessException {
        EventType<String> event = createEvent(PlayerState.changed(player -> this.value, (player, previous, current) -> previous + ">" + current));
        this.joinWorld();
        EventType.Listener old = event.listen(change -> this.log.add("old " + change));
        this.tick("a");
        EventType.Listener replacement = event.listen(change -> this.log.add("new " + change));
        old.remove();
        this.tick("b");
        replacement.remove();
        assertEquals(List.of("new a>b"), this.log);
    }

    @Test
    void statesStartButNeverStopWithTheWorld() throws IllegalAccessException {
        EventType.Listener started = this.listen(PlayerState.started(player -> this.state, player -> "started"));
        EventType.Listener stopped = this.listen(PlayerState.stopped(player -> this.state, player -> "stopped"));
        this.tick(false);
        this.joinWorld();
        this.tick(true);
        this.joinWorld();
        this.tick(false);
        this.minecraft.player = null;
        this.tick(false);
        assertEquals(List.of("started"), this.log);
        started.remove();
        stopped.remove();
    }

    @Test
    void lastValuesDontGetIntoTheNextWorld() throws IllegalAccessException {
        EventType.Listener listener = this.listen(PlayerState.<String, String>changedFrom((player, previous) -> previous + this.value, (player, previous, current) -> current));
        this.tick("a");
        this.joinWorld();
        this.tick("a");
        this.tick("b");
        this.joinWorld();
        this.tick("c");
        listener.remove();
        assertEquals(List.of("nulla", "nullab", "nullc"), this.log);
    }

}
