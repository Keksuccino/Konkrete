package de.keksuccino.persephone.level;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LevelTopicClientTest {

    private static final int LONG_ENOUGH_TO_BE_UNUSED = 300;

    private final AtomicReference<Object> session = new AtomicReference<>(new Object());
    private final List<Set<LevelTopic>> sent = new ArrayList<>();
    private final Map<LevelTopic, FakeUser> users = new EnumMap<>(LevelTopic.class);
    private boolean serverReady = true;
    private final LevelTopicClient client = new LevelTopicClient(this.session::get, topics -> {
        if (this.serverReady) this.sent.add(Set.copyOf(topics));
        return this.serverReady;
    });

    @BeforeEach
    void addUsers() {
        for (LevelTopic topic : LevelTopic.values()) {
            FakeUser user = new FakeUser();
            this.users.put(topic, user);
            this.client.addUser(topic, user);
        }
    }

    @Test
    void serverOnlyGetsAskedForUsedTopics() {
        this.tick(5);
        assertEquals(List.of(), this.sent);

        this.client.use(LevelTopic.RAIDS);
        this.tick(5);
        this.client.use(LevelTopic.STRUCTURE_PIECES);
        this.client.use(LevelTopic.RAIDS);
        this.tick(5);

        assertEquals(List.of(Set.of(LevelTopic.RAIDS), Set.of(LevelTopic.RAIDS, LevelTopic.STRUCTURE_PIECES)), this.sent);
    }

    @Test
    void unusedTopicsGetCancelledAndForgotten() {
        this.users.get(LevelTopic.STRUCTURE_PIECES).listeners = true;
        this.client.use(LevelTopic.RAIDS);
        this.tick(1);

        this.tick(LONG_ENOUGH_TO_BE_UNUSED);

        assertEquals(List.of(Set.of(LevelTopic.RAIDS, LevelTopic.STRUCTURE_PIECES), Set.of(LevelTopic.STRUCTURE_PIECES)), this.sent);
        assertEquals(1, this.users.get(LevelTopic.RAIDS).clears);
        assertEquals(0, this.users.get(LevelTopic.STRUCTURE_PIECES).clears);
    }

    @Test
    void topicsStayWhileSomethingAsksForThem() {
        for (int i = 0; i < 20; i++) {
            this.client.use(LevelTopic.RAIDS);
            this.tick(50);
        }

        assertEquals(List.of(Set.of(LevelTopic.RAIDS)), this.sent);
    }

    @Test
    void everyServerGetsAskedAsSoonAsItIsReady() {
        this.users.get(LevelTopic.RAIDS).listeners = true;
        this.serverReady = false;
        this.tick(5);
        assertEquals(List.of(), this.sent);

        this.serverReady = true;
        this.tick(5);
        this.session.set(null);
        this.tick(5);
        this.session.set(new Object());
        this.tick(5);

        assertEquals(List.of(Set.of(LevelTopic.RAIDS), Set.of(LevelTopic.RAIDS)), this.sent);
    }

    private void tick(int count) {
        for (int i = 0; i < count; i++) {
            this.client.tick();
        }
    }

    private static final class FakeUser implements LevelTopicClient.User {

        private boolean listeners = false;
        private int clears = 0;

        @Override
        public boolean hasListeners() {
            return this.listeners;
        }

        @Override
        public void clear() {
            this.clears++;
        }

    }

}
