package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.registry.Availability;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SharedSourceTest {

    private final List<String> log = new ArrayList<>();
    private final SharedSource source = new SharedSource(() -> {
        this.log.add("start");
        return () -> this.log.add("stop");
    });
    private final EventType<String> first = EventType.<String>builder("first", Availability.EVERYWHERE).source(this.source.forEvent()).build();
    private final EventType<String> second = EventType.<String>builder("second", Availability.EVERYWHERE).source(this.source.forEvent()).build();

    @Test
    void runsOnceWhileAnyEventHasListeners() {
        EventType.Listener firstListener = this.first.listen(data -> {});
        EventType.Listener secondListener = this.second.listen(data -> {});
        EventType.Listener anotherListener = this.second.listen(data -> {});
        firstListener.remove();
        secondListener.remove();
        assertEquals(List.of("start"), this.log);

        anotherListener.remove();
        anotherListener.remove();
        assertEquals(List.of("start", "stop"), this.log);

        this.first.listen(data -> {}).remove();
        assertEquals(List.of("start", "stop", "start", "stop"), this.log);
    }

}
