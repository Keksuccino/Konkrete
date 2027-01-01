package de.keksuccino.persephone.level;

import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LevelTopicServerTest {

    private final List<TestPlayer> players = new ArrayList<>();

    @BeforeAll
    static void createRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void removePlayers() {
        this.players.forEach(player -> LevelTopicServer.setTopics(player, Set.of()));
        LevelTopicServer.tick();
    }

    private TestPlayer join() {
        TestPlayer player = TestInstances.allocate(TestPlayer.class);
        player.setId(this.players.size() + 1);
        player.connection = TestInstances.allocate(ServerGamePacketListenerImpl.class);
        player.connection.player = player;
        this.players.add(player);
        return player;
    }

    @Test
    void topicsAreNeededUntilTheLastPlayerCancelsThem() {
        TestPlayer first = this.join();
        TestPlayer second = this.join();
        assertFalse(LevelTopicServer.isNeeded(LevelTopic.ENTITY_SPAWNS));

        LevelTopicServer.setTopics(first, Set.of(LevelTopic.ENTITY_SPAWNS));
        LevelTopicServer.setTopics(second, Set.of(LevelTopic.ENTITY_SPAWNS, LevelTopic.ENTITY_DEATHS));
        assertTrue(LevelTopicServer.isNeeded(LevelTopic.ENTITY_SPAWNS));
        assertEquals(Set.of(first, second), Set.copyOf(LevelTopicServer.getPlayers(LevelTopic.ENTITY_SPAWNS)));
        assertEquals(List.of(second), LevelTopicServer.getPlayers(LevelTopic.ENTITY_DEATHS));

        LevelTopicServer.setTopics(second, Set.of(LevelTopic.ENTITY_SPAWNS));
        LevelTopicServer.tick();
        assertTrue(LevelTopicServer.isNeeded(LevelTopic.ENTITY_SPAWNS));
        assertFalse(LevelTopicServer.isNeeded(LevelTopic.ENTITY_DEATHS));

        LevelTopicServer.setTopics(first, Set.of());
        LevelTopicServer.setTopics(second, Set.of());
        LevelTopicServer.tick();
        assertFalse(LevelTopicServer.isNeeded(LevelTopic.ENTITY_SPAWNS));
    }

    /** Players never cancel anything when they leave. */
    @Test
    void playersWhoLeftNeedNothing() {
        TestPlayer player = this.join();
        LevelTopicServer.setTopics(player, Set.of(LevelTopic.ENTITY_DEATHS));
        player.disconnected = true;

        assertEquals(List.of(), LevelTopicServer.getPlayers(LevelTopic.ENTITY_DEATHS));
        LevelTopicServer.tick();
        assertFalse(LevelTopicServer.isNeeded(LevelTopic.ENTITY_DEATHS));
    }

    private static final class TestPlayer extends ServerPlayer {

        private boolean disconnected;

        private TestPlayer() {
            super(null, null, null, null);
        }

        @Override
        public boolean hasDisconnected() {
            return this.disconnected;
        }

    }

}
