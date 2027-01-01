package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenEventsTest {

    private final Screen first = TestInstances.allocate(TestScreen.class);
    private final Screen second = TestInstances.allocate(TestScreen.class);
    private final Screen third = TestInstances.allocate(TestScreen.class);
    private final List<EventType.Listener> listeners = new ArrayList<>();
    private final List<String> happened = new ArrayList<>();
    private Screen openScreen;

    @AfterEach
    void reset() {
        this.listeners.forEach(EventType.Listener::remove);
        this.setScreen(null);
    }

    @Test
    void replacingAScreenClosesTheOldOneFirst() {
        this.record();
        this.setScreen(this.first);
        this.setScreen(this.second);
        this.setScreen(null);
        this.setScreen(null);
        assertEquals(List.of("opened 1", "closed 1", "opened 2", "closed 2"), this.happened);
    }

    @Test
    void openingTheSameScreenAgainIsNoEvent() {
        this.record();
        this.setScreen(this.first);
        this.setScreen(this.first);
        assertEquals(List.of("opened 1"), this.happened);
    }

    @Test
    void screensThatAreAlreadyOpenOnlyClose() {
        this.setScreen(this.first);
        this.record();
        this.setScreen(this.first);
        assertTrue(this.happened.isEmpty());
        this.setScreen(null);
        assertEquals(List.of("closed 1"), this.happened);
    }

    // The second listener comes after the one that replaces the screen, and still has to get everything in the right order
    @Test
    void listenersCanReplaceTheOpenedScreen() {
        this.listen(ScreenEvents.OPENED, screen -> { if (screen == this.first) this.setScreen(this.second); });
        this.record();
        this.setScreen(this.first);
        assertEquals(List.of("opened 1", "closed 1", "opened 2"), this.happened);
    }

    @Test
    void nobodyGetsToldAboutScreensThatGotReplacedWhileTheOldOneClosed() {
        this.listen(ScreenEvents.CLOSED, screen -> { if (screen == this.first) this.setScreen(this.third); });
        this.record();
        this.setScreen(this.first);
        this.setScreen(this.second);
        this.setScreen(null);
        assertEquals(List.of("opened 1", "closed 1", "opened 3", "closed 3"), this.happened);
    }

    @Test
    void listenersCanKeepAScreenOpen() {
        this.listen(ScreenEvents.CLOSED, this::setScreen);
        this.record();
        this.setScreen(this.first);
        this.setScreen(null);
        assertEquals(List.of("opened 1", "closed 1", "opened 1"), this.happened);
        assertEquals(this.first, this.openScreen);
        this.listeners.removeFirst().remove();
    }

    @Test
    void listenersThatReplaceEachOthersScreensDontFreezeTheGame() {
        EventType.Listener loop = ScreenEvents.OPENED.listen(screen -> this.setScreen((screen == this.first) ? this.second : this.first));
        this.setScreen(this.first);
        loop.remove();
        // Everything works like before after that
        this.record();
        this.setScreen(null);
        this.setScreen(this.third);
        assertEquals("opened 3", this.happened.getLast());
        assertEquals(2, this.happened.size());
    }

    @Test
    void variablesDescribeTheScreen() {
        List<String> values = new ArrayList<>();
        this.listeners.add(EventTrigger.of(ScreenEvents.OPENED).listen(context -> values.add(context.getVariables().get("screen_class") + "|" + context.getVariables().get("screen_title"))));
        this.setScreen(TestInstances.allocate(TitledScreen.class));
        // Some mods have screens without a title
        this.setScreen(this.first);
        assertEquals(List.of(TitledScreen.class.getName() + "|Shop", TestScreen.class.getName() + "|"), values);
    }

    /**
     * Does what the mixin does after vanilla opened the screen.
     */
    private void setScreen(Screen screen) {
        this.openScreen = screen;
        ScreenEvents.update(() -> this.openScreen);
    }

    private void record() {
        this.listen(ScreenEvents.OPENED, screen -> this.happened.add("opened " + this.getNumber(screen)));
        this.listen(ScreenEvents.CLOSED, screen -> this.happened.add("closed " + this.getNumber(screen)));
    }

    private void listen(EventType<Screen> event, Consumer<Screen> action) {
        this.listeners.add(event.listen(action));
    }

    private int getNumber(Screen screen) {
        return (screen == this.first) ? 1 : ((screen == this.second) ? 2 : 3);
    }

    private static class TestScreen extends Screen {

        private TestScreen() {
            super(Component.empty());
        }

    }

    private static class TitledScreen extends TestScreen {

        @Override
        public Component getTitle() {
            return Component.literal("§cShop");
        }

    }

}
