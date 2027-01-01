package de.keksuccino.persephone.level.raid;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientRaidsTest {

    private static final RaidSnapshot FIRST = new RaidSnapshot(5, 1, List.of(new RaidSnapshot.Raider(Identifier.withDefaultNamespace("pillager"), new UUID(0L, 1L))));
    private static final RaidSnapshot FIRST_UPDATED = new RaidSnapshot(5, 2, List.of());
    private static final RaidSnapshot SECOND = new RaidSnapshot(3, 1, List.of());

    private final AtomicReference<Object> session = new AtomicReference<>(new Object());
    private final ClientRaids raids = new ClientRaids(this.session::get);

    @Test
    void raidIsActiveUntilThePlayerLeavesItOrItGetsRemoved() {
        assertNull(this.raids.getActive());

        this.apply(RaidEvent.Type.STARTED, 1, FIRST);
        assertSame(FIRST, this.raids.getActive());
        this.apply(RaidEvent.Type.LEFT, 1, null);
        assertNull(this.raids.getActive());

        this.apply(RaidEvent.Type.ENTERED, 1, FIRST);
        this.apply(RaidEvent.Type.UPDATED, 1, FIRST_UPDATED);
        assertSame(FIRST_UPDATED, this.raids.getActive());
        this.apply(RaidEvent.Type.FINISHED, 1, FIRST);
        assertSame(FIRST, this.raids.getActive());
        this.apply(RaidEvent.Type.REMOVED, 1, null);
        assertNull(this.raids.getActive());
    }

    /** The server only tells that the player left. */
    @Test
    void raidsThatAreGoneStillTellTheirLastState() {
        for (RaidEvent.Type type : List.of(RaidEvent.Type.LEFT, RaidEvent.Type.REMOVED)) {
            this.apply(RaidEvent.Type.ENTERED, 1, FIRST);
            this.apply(RaidEvent.Type.UPDATED, 1, FIRST_UPDATED);
            assertSame(FIRST_UPDATED, this.raids.apply(new RaidEvent(type, 1, null, false)).raid());
            assertNull(this.raids.apply(new RaidEvent(type, 1, null, false)).raid());
        }
    }

    @Test
    void lastEnteredRaidIsTheActiveOne() {
        this.apply(RaidEvent.Type.ENTERED, 1, FIRST);
        this.apply(RaidEvent.Type.ENTERED, 2, SECOND);

        this.apply(RaidEvent.Type.UPDATED, 1, FIRST_UPDATED);
        assertSame(SECOND, this.raids.getActive());

        // Without leaving it before, because the server could only have told about it again
        this.apply(RaidEvent.Type.ENTERED, 1, FIRST);
        assertSame(FIRST, this.raids.getActive());

        this.apply(RaidEvent.Type.LEFT, 1, null);
        assertSame(SECOND, this.raids.getActive());
    }

    @Test
    void raidsOfAnotherServerDontCount() {
        this.apply(RaidEvent.Type.ENTERED, 1, FIRST);
        this.session.set(null);
        assertNull(this.raids.getActive());

        this.session.set(new Object());
        assertNull(this.raids.getActive());

        this.apply(RaidEvent.Type.ENTERED, 2, SECOND);
        this.apply(RaidEvent.Type.LEFT, 2, null);
        assertNull(this.raids.getActive());
    }

    /** "No raid" and "no answer yet" are different things. */
    @Test
    void knowsIfTheServerAnswered() {
        assertFalse(this.raids.areKnown());
        this.raids.markAsKnown();
        assertTrue(this.raids.areKnown());
        assertNull(this.raids.getActive());

        this.raids.clear();
        assertFalse(this.raids.areKnown());
        this.apply(RaidEvent.Type.ENTERED, 1, FIRST);
        this.raids.markAsKnown();
        assertSame(FIRST, this.raids.getActive());

        this.session.set(new Object());
        assertFalse(this.raids.areKnown());
    }

    private void apply(@NotNull RaidEvent.Type type, int raidId, @Nullable RaidSnapshot raid) {
        this.raids.apply(new RaidEvent(type, raidId, raid, false));
    }

}
