package de.keksuccino.persephone.rendering.texture;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.media.image.LogCapture;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextureReleaserTest {

    @Test
    void waitsForTheNextFrameAndKeepsTheOrder() throws Exception {
        List<Integer> released = new ArrayList<>();
        TextureReleaser.run(() -> released.add(1));
        Thread otherThread = new Thread(() -> TextureReleaser.close(() -> released.add(2)));
        otherThread.start();
        otherThread.join();
        TextureReleaser.run(() -> TextureReleaser.run(() -> released.add(4)));
        TextureReleaser.run(() -> released.add(3));
        assertEquals(List.of(), released);

        ClientHooks.FRAME_START.run();
        assertEquals(List.of(1, 2, 3, 4), released);
        ClientHooks.FRAME_START.run();

        assertEquals(List.of(1, 2, 3, 4), released);
    }

    @Test
    void failureDoesntStopTheOtherOnes() {
        List<Integer> released = new ArrayList<>();
        try (LogCapture problems = LogCapture.problemsOf(TextureReleaser.class)) {
            TextureReleaser.run(() -> { throw new IllegalStateException("Test"); });
            TextureReleaser.close(() -> { throw new IOException("Test"); });
            TextureReleaser.run(() -> released.add(1));

            ClientHooks.FRAME_START.run();

            assertEquals(2, problems.messages().size());
        }
        assertEquals(List.of(1), released);
    }

}
