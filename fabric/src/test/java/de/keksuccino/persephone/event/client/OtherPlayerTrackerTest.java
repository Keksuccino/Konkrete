package de.keksuccino.persephone.event.client;

import com.mojang.authlib.GameProfile;
import de.keksuccino.persephone.event.EventType;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.world.level.GameType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OtherPlayerTrackerTest {

    private static final int LONG_ENOUGH_TO_BE_GONE = 20;
    private static final GameProfile SELF = player("Steve");
    private static final GameProfile ALEX = player("Alex");
    private static final GameProfile EFE = player(".Efe_123");

    private final Queue<Runnable> nextTick = new ArrayDeque<>();
    private final OtherPlayerTracker tracker = new OtherPlayerTracker(this.nextTick::add);
    private final Map<UUID, PlayerInfo> list = new HashMap<>();
    private final List<String> happened = new ArrayList<>();
    private final List<EventType.Listener> listeners = new ArrayList<>();

    @BeforeEach
    void listen() {
        this.listeners.add(SessionEvents.OTHER_PLAYER_JOINED.listen(player -> this.happened.add("+" + player.name())));
        this.listeners.add(SessionEvents.OTHER_PLAYER_LEFT.listen(player -> this.happened.add("-" + player.name())));
    }

    @AfterEach
    void removeListeners() {
        this.listeners.forEach(EventType.Listener::remove);
    }

    @Test
    void playersWhoAreAlreadyThereOnlyLeave() {
        this.add(true, ALEX);
        this.add(true, SELF);
        this.tracker.onWorldVisible();
        this.add(true, EFE);
        this.expect("+.Efe_123");

        this.remove(ALEX, EFE);
        this.tick(LONG_ENOUGH_TO_BE_GONE);
        this.expect("-Alex", "-.Efe_123");
    }

    @Test
    void playersWhoLeaveWhileTheWorldLoadsWereNeverThere() {
        this.add(true, ALEX);
        this.remove(ALEX);
        this.tracker.onWorldVisible();
        this.tick(LONG_ENOUGH_TO_BE_GONE);
        this.expect();

        this.add(true, ALEX);
        this.expect("+Alex");
    }

    @Test
    void respawningIsNoNewStart() {
        this.tracker.onWorldVisible();
        this.add(true, ALEX);
        this.tracker.onWorldVisible();
        this.add(true, ALEX, EFE);
        this.expect("+Alex", "+.Efe_123");
    }

    @Test
    void hiddenEntriesDontCountUntilTheyShowUp() {
        this.tracker.onWorldVisible();
        this.add(false, ALEX, EFE);
        this.remove(EFE);
        this.tick(LONG_ENOUGH_TO_BE_GONE);
        this.expect();

        this.update(EnumSet.of(Action.UPDATE_LISTED), true, ALEX);
        this.expect("+Alex");
        // Hiding them doesn't mean that they left
        this.update(EnumSet.of(Action.UPDATE_LISTED), false, ALEX);
        this.update(EnumSet.of(Action.UPDATE_LISTED), true, ALEX);
        this.update(EnumSet.of(Action.UPDATE_LATENCY), false, ALEX);
        this.tick(LONG_ENOUGH_TO_BE_GONE);
        this.expect();

        this.remove(ALEX);
        this.tick(LONG_ENOUGH_TO_BE_GONE);
        this.expect("-Alex");
    }

    @Test
    void changedPlayersDontLeave() {
        this.tracker.onWorldVisible();
        this.add(true, ALEX);
        this.expect("+Alex");

        GameProfile renamed = new GameProfile(ALEX.id(), "Alexandra");
        this.remove(ALEX);
        this.tick(1);
        this.add(false, renamed);
        this.tick(LONG_ENOUGH_TO_BE_GONE);
        this.update(EnumSet.of(Action.UPDATE_LISTED), true, renamed);
        this.expect();

        this.remove(renamed);
        this.tick(LONG_ENOUGH_TO_BE_GONE);
        this.add(true, ALEX);
        this.expect("-Alexandra", "+Alex");
    }

    @Test
    void theSecondRemovalStartsToWaitFromTheBeginning() {
        this.tracker.onWorldVisible();
        this.add(true, ALEX);
        for (int i = 0; i < LONG_ENOUGH_TO_BE_GONE; i++) {
            this.remove(ALEX);
            this.tick(2);
            this.add(true, ALEX);
        }
        this.expect("+Alex");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Two Words", "ThisNameIsTooLong", "\u00a7aOnline", "NPC"})
    void entriesThatAreNoPlayersDontCount(String name) {
        // Version 2, like NPC plugins mark them
        UUID id = name.equals("NPC") ? UUID.fromString("069a79f4-44e9-2726-a5be-fca90e38aaf5") : UUID.randomUUID();
        GameProfile entry = new GameProfile(id, name);
        this.tracker.onWorldVisible();
        this.add(true, entry, SELF);
        this.remove(entry, SELF);
        this.tick(LONG_ENOUGH_TO_BE_GONE);
        this.expect();
    }

    @Test
    void nothingHappensAfterThePlayerLeft() {
        this.tracker.onWorldVisible();
        this.add(true, ALEX);
        this.expect("+Alex");
        this.remove(ALEX);
        // A listener that leaves while there are more players in the packet
        this.listeners.add(SessionEvents.OTHER_PLAYER_JOINED.listen(player -> this.tracker.close()));
        this.add(true, EFE, player("Ari"));
        this.remove(EFE);
        this.add(true, player("Zuri"));
        this.tick(LONG_ENOUGH_TO_BE_GONE);
        this.expect("+.Efe_123");
    }

    // The game can still need the world for the other packets of a bundle at this moment, and listeners can leave it
    @Test
    void listenersWaitUntilTheGameHandledThePacket() {
        this.tracker.onWorldVisible();
        this.add(true, ALEX);
        assertEquals(List.of(), this.happened);
        this.expect("+Alex");
    }

    /**
     * Runs a tick first, because listeners always wait for the next one.
     */
    private void expect(String... events) {
        this.tick(1);
        assertEquals(List.of(events), this.happened);
        this.happened.clear();
    }

    private void tick(int count) {
        for (int i = 0; i < count; i++) {
            List<Runnable> tasks = List.copyOf(this.nextTick);
            this.nextTick.clear();
            tasks.forEach(Runnable::run);
        }
    }

    private void add(boolean listed, GameProfile... players) {
        for (GameProfile player : players) this.list.putIfAbsent(player.id(), new PlayerInfo(player, false));
        this.update(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), listed, players);
    }

    private void remove(GameProfile... players) {
        for (GameProfile player : players) this.list.remove(player.id());
        this.tracker.onRemoved(new ClientboundPlayerInfoRemovePacket(Arrays.stream(players).map(GameProfile::id).toList()));
    }

    private void update(EnumSet<Action> actions, boolean listed, GameProfile... players) {
        List<ClientboundPlayerInfoUpdatePacket.Entry> entries = Arrays.stream(players).map(player -> new ClientboundPlayerInfoUpdatePacket.Entry(player.id(), player, listed, 0, GameType.SURVIVAL, null, true, 0, null)).toList();
        // The real constructor needs players of a server
        this.tracker.onUpdated(new ClientboundPlayerInfoUpdatePacket(actions, List.of()) {
            @Override
            public List<Entry> entries() {
                return entries;
            }
        }, this.list, SELF.id());
    }

    private static GameProfile player(String name) {
        return new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name);
    }

}
