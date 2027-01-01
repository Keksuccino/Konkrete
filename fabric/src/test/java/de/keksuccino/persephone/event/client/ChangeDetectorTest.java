package de.keksuccino.persephone.event.client;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChangeDetectorTest {

    private final ChangeDetector<String> detector = new ChangeDetector<>();

    /**
     * @param values The values after every tick in this session.
     * @return All changes, like {@code old>new}.
     */
    private List<String> update(@Nullable Object session, String... values) {
        List<String> changes = new ArrayList<>();
        for (String value : values) {
            ChangeDetector.Change<String> change = this.detector.update(session, value);
            if (change != null) changes.add(change.previous() + ">" + change.current());
        }
        return changes;
    }

    @Test
    void firstValueInTheMiddleOfTheGameIsNoChange() {
        assertEquals(List.of("a>b", "b>a"), this.update("world", "a", "a", "b", null, "b", "a"));
    }

    @Test
    void firstValueAfterJoiningIsAChange() {
        assertEquals(List.of(), this.update(null, null, "ignored"));
        assertEquals(List.of("null>a", "a>b"), this.update("first", null, null, "a", "a", "b"));
        assertEquals(List.of(), this.update(null, (String)null));
        assertEquals(List.of("null>b"), this.update("second", "b", "b"));
        // Proxies send players to another server without a moment in between
        assertEquals(List.of("null>b"), this.update("third", "b"));
    }

    @Test
    void lateValuesStillBelongToTheStart() {
        assertEquals(List.of("a>b"), this.update("world", null, null, "a", "b"));
    }

    @Test
    void joiningCountsAlsoIfThereNeverWasAValueBefore() {
        assertEquals(List.of(), this.update("first", null, null));
        assertEquals(List.of("null>a"), this.update("second", null, "a"));
    }

}
