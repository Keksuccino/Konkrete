package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.testing.TestInstances;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameEventsTest {

    private final List<String> happened = new ArrayList<>();
    private EventType.Listener listener;

    @AfterEach
    void removeListener() {
        if (this.listener != null) this.listener.remove();
    }

    // The game directory is a relative path if the launcher doesn't set one
    @Test
    void screenshotsArriveInTheMainThreadWithTheirCompletePath() throws InterruptedException {
        File file = new File(new File("."), "screenshots/test.png");
        // Nobody listens yet, so this one must not show up later
        GameEvents.onScreenshotSaved(file);
        this.listener = GameEvents.SCREENSHOT_TAKEN.listen(path -> this.happened.add(path + " in " + Thread.currentThread().getName()));
        Thread thread = new Thread(() -> GameEvents.onScreenshotSaved(file));
        thread.start();
        thread.join();
        assertTrue(this.happened.isEmpty());
        ClientExecutor.INSTANCE.runTasks();
        assertEquals(List.of(Path.of("screenshots", "test.png").toAbsolutePath() + " in " + Thread.currentThread().getName()), this.happened);
    }

    @Test
    void bothTimestampsHaveTheSameTime() {
        this.listener = EventTrigger.of(GameEvents.CLOSING).listen(context -> this.happened.add(context.getVariables().get("timestamp_millis") + "|" + context.getVariables().get("timestamp_iso")));
        GameEvents.CLOSING.fire(new GameEvents.GameClosing(TestInstances.allocate(Minecraft.class), Instant.ofEpochMilli(1798831800123L)));
        assertEquals(List.of("1798831800123|" + Instant.ofEpochMilli(1798831800123L)), this.happened);
    }

}
