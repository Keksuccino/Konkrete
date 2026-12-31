package de.keksuccino.persephone.rendering.overlay;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.rendering.overlay.TestOverlays.TestOverlay;
import de.keksuccino.persephone.rendering.overlay.TestOverlays.TestScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.junit.jupiter.api.Test;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static de.keksuccino.persephone.rendering.overlay.TestOverlays.createScreen;
import static de.keksuccino.persephone.rendering.overlay.TestOverlays.id;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverlayInputTest {

    private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
    private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;

    private final TestScreen firstScreen = createScreen();
    private final AtomicReference<Screen> screen = new AtomicReference<>(this.firstScreen);
    private final OverlayStack stack = new OverlayStack(this.screen::get, List.of());
    private final TestOverlay lower = new TestOverlay();
    private final TestOverlay upper = new TestOverlay();
    private final AtomicReference<TestOverlay> closed = new AtomicReference<>();
    private final OverlaySlot lowerSlot = this.stack.add(id("lower"), List::size).setOverlay(this.lower);
    private final OverlaySlot upperSlot = this.stack.add(id("upper"), List::size).setOverlay(this.upper);
    private final Set<Integer> held = new HashSet<>();
    private long time = 1000L;
    private final OverlayInput input = new OverlayInput(this.stack, key -> (key.getValue() == InputConstants.KEY_F11) && (key.getType() == InputConstants.Type.KEYBOARD), this.held::contains, () -> this.time);

    // Mouse

    @Test
    void theTopOverlayThatUsesAnInputKeepsItFromEverythingBelow() {
        this.lower.use("press", "scroll");
        assertTrue(this.press(LEFT));
        this.upper.use("scroll");
        assertTrue(this.input.scroll(0.0D, 0.0D, 0.0D, 1.0D));
        this.input.move(0.0D, 0.0D);
        assertEquals(List.of("press", "scroll", "move"), this.upper.calls);
        assertEquals(List.of("press", "move"), this.lower.calls);
    }

    @Test
    void onlyTheOverlayThatUsedThePressGetsTheRest() {
        this.lower.use("press");
        this.upper.use("drag", "release");
        assertTrue(this.press(LEFT));
        assertTrue(this.drag(LEFT));
        assertFalse(this.drag(RIGHT));
        assertTrue(this.release(LEFT));
        assertFalse(this.release(LEFT));
        assertEquals(List.of("press", "drag", "release"), this.lower.calls);
        assertEquals(List.of("press"), this.upper.calls);
    }

    @Test
    void pressesOfTheScreenStayWithTheScreen() {
        this.upper.use("drag", "release");
        assertFalse(this.press(LEFT));
        assertFalse(this.drag(LEFT));
        assertFalse(this.release(LEFT));
        assertEquals(List.of("press"), this.upper.calls);
    }

    @Test
    void remembersWhereTheUserDragsSomething() {
        this.lower.use("press");
        this.press(LEFT);
        assertTrue(this.input.isDraggingIn(this.lowerSlot));
        assertFalse(this.input.isDraggingIn(this.upperSlot));
        assertFalse(this.input.isDraggingInScreen());
        this.lower.used.clear();
        this.press(RIGHT);
        assertTrue(this.input.isDraggingInScreen());
        this.release(LEFT);
        this.release(RIGHT);
        assertFalse(this.input.isDraggingIn(this.lowerSlot));
        assertFalse(this.input.isDraggingInScreen());
    }

    @Test
    void theOverlayFinishesItsPressWhenTheScreenChangesOrItGetsHidden() {
        this.upper.use("press");
        this.press(LEFT);
        this.screen.set(createScreen());
        assertTrue(this.drag(LEFT));
        this.upperSlot.visibleWhen(screen -> false);
        this.screen.set(null);
        assertTrue(this.release(LEFT));
        assertEquals(List.of("press", "drag", "release"), this.upper.calls);
    }

    @Test
    void nobodyGetsTheRestIfTheOverlayLeftItsSlot() {
        this.upper.use("press");
        this.lower.use("press");
        TestOverlay replacement = new TestOverlay();
        this.upper.onClick = () -> this.upperSlot.setOverlay(replacement);
        assertTrue(this.press(LEFT));
        assertTrue(this.drag(LEFT));
        assertTrue(this.release(LEFT));
        assertEquals(List.of("press"), this.upper.calls);
        assertEquals(List.of(), replacement.calls);
        this.upperSlot.remove();
        assertTrue(this.press(LEFT));
        this.lowerSlot.remove();
        assertTrue(this.release(LEFT));
        assertEquals(List.of("press"), this.lower.calls);
    }

    @Test
    void theNextScreenDoesntGetThePressThatOpenedIt() {
        this.upper.onClick = () -> this.screen.set(createScreen());
        assertTrue(this.press(LEFT));
        assertEquals(List.of(), this.lower.calls);
        assertTrue(this.release(LEFT));
    }

    @Test
    void lostReleasesEndPressesUntilTheNextOne() {
        this.upper.use("press");
        this.press(LEFT);
        this.input.dropLostPresses();
        assertTrue(this.input.isDraggingIn(this.upperSlot));
        this.held.clear();
        this.input.dropLostPresses();
        assertFalse(this.input.isDraggingIn(this.upperSlot));
        assertTrue(this.drag(LEFT));
        assertTrue(this.release(LEFT));
        assertEquals(List.of("press"), this.upper.calls);
        this.press(LEFT);
        this.held.clear();
        this.input.dropLostPresses();
        this.press(LEFT);
        assertTrue(this.release(LEFT));
        assertEquals("release", this.upper.calls.getLast());
        this.upper.used.clear();
        this.press(LEFT);
        assertTrue(this.input.isDraggingInScreen());
        this.held.clear();
        this.input.dropLostPresses();
        assertFalse(this.input.isDraggingInScreen());
    }

    @Test
    void aNewPressReplacesOneWithoutRelease() {
        this.upper.use("press");
        this.press(LEFT);
        this.upper.used.clear();
        assertFalse(this.press(LEFT));
        assertFalse(this.drag(LEFT));
        assertFalse(this.release(LEFT));
    }

    @Test
    void anOverlayCanGetANewPressWhileItHandlesTheRelease() {
        this.upperSlot.setOverlay(new TestOverlay() {
            @Override
            public boolean mouseReleased(MouseButtonEvent event) {
                upperSlot.setOverlay(null);
                lower.use("press");
                assertTrue(press(LEFT));
                return true;
            }
        }.use("press"));
        this.press(LEFT);
        assertTrue(this.release(LEFT));
        assertTrue(this.drag(LEFT));
        assertEquals(List.of("press", "drag"), this.lower.calls);
    }

    @Test
    void doubleClicksNeedTheSameOverlayAndButtonWithinAShortTime() {
        this.upper.use("press");
        this.press(LEFT);
        this.time += 249L;
        this.press(LEFT);
        this.press(RIGHT);
        this.time += 250L;
        this.press(RIGHT);
        this.upper.used.clear();
        this.press(RIGHT);
        this.press(RIGHT);
        assertEquals(List.of("press", "press double", "press", "press", "press double", "press"), this.upper.calls);
    }

    // Keyboard

    @Test
    void theReleaseOfAKeyGoesWhereItsPressWent() {
        this.upper.use("keyRelease");
        assertFalse(this.pressKey(InputConstants.KEY_A, false));
        assertFalse(this.releaseKey(InputConstants.KEY_A));
        this.upper.use("key").used.remove("keyRelease");
        assertTrue(this.pressKey(InputConstants.KEY_A, false));
        this.upper.used.clear();
        // The key is still held, but the overlay doesn't need it anymore
        assertTrue(this.pressKey(InputConstants.KEY_A, true));
        assertTrue(this.releaseKey(InputConstants.KEY_A));
        assertFalse(this.releaseKey(InputConstants.KEY_A));
        assertFalse(this.pressKey(InputConstants.KEY_A, true));
    }

    @Test
    void theGameGetsAllReleasesOfKeysWithoutAScreen() {
        this.upper.use("key");
        assertTrue(this.pressKey(InputConstants.KEY_SPACE, false));
        this.screen.set(null);
        assertFalse(this.releaseKey(InputConstants.KEY_SPACE));
    }

    @Test
    void activeTextFieldsKeepAllKeysExceptForEscapeAndTheOnesOfTheGame() {
        this.upper.focused = true;
        this.upper.typing = true;
        this.lower.use("key", "type", "preedit");
        assertTrue(this.pressKey(InputConstants.KEY_A, false));
        assertTrue(this.input.typeCharacter(new CharacterEvent('a')));
        assertTrue(this.input.updatePreedit(null));
        assertEquals(List.of(), this.lower.calls);
        assertEquals(List.of("key", "type", "preedit"), this.upper.calls);
        assertFalse(this.pressKey(InputConstants.KEY_F11, false));
        assertFalse(this.releaseKey(InputConstants.KEY_F11));
        assertEquals(3, this.upper.calls.size());
        assertTrue(this.pressKey(InputConstants.KEY_ESCAPE, false));
        assertEquals(List.of("key"), this.lower.calls);
        this.upper.focused = false;
        assertFalse(this.input.updatePreedit(null));
    }

    // Focus

    @Test
    void aPressMovesTheFocus() {
        this.lower.focused = true;
        this.upper.focused = true;
        this.upper.use("press");
        this.press(LEFT);
        assertFalse(this.lower.focused);
        assertTrue(this.upper.focused);
        assertEquals(1, this.firstScreen.clearedFocus);
        this.upper.used.clear();
        assertFalse(this.press(LEFT));
        assertFalse(this.upper.focused);
    }

    @Test
    void overlaysThatDontWantTheFocusLeaveItWhereItIs() {
        this.lower.focused = true;
        this.upper.use("press");
        this.press(LEFT);
        assertTrue(this.lower.focused);
        assertEquals(0, this.firstScreen.clearedFocus);
    }

    @Test
    void anOverlayThatRemovesItselfDoesntKeepTheFocus() {
        // Containers give the button the focus after it got clicked
        this.upperSlot.setOverlay(new TestOverlay() {
            @Override
            public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                upperSlot.setOverlay(null);
                this.focused = true;
                closed.set(this);
                return true;
            }
        });
        assertTrue(this.press(LEFT));
        assertFalse(this.closed.get().focused);
    }

    @Test
    void openingAnotherScreenTakesTheFocus() {
        this.upper.focused = true;
        this.input.moveFocusToScreen();
        assertFalse(this.upper.focused);
        // Containers need the focus until the end of a drag
        this.upper.use("press");
        this.press(LEFT);
        this.press(RIGHT);
        this.upper.focused = true;
        this.input.moveFocusToScreen();
        this.release(LEFT);
        assertTrue(this.upper.focused);
        this.release(RIGHT);
        assertFalse(this.upper.focused);
    }

    @Test
    void aPressThatOpensAnotherScreenKeepsTheFocusOnlyUntilTheRelease() {
        this.upper.use("press").onClick = () -> {
            this.screen.set(createScreen());
            this.input.moveFocusToScreen();
            this.upper.focused = true;
        };
        this.press(LEFT);
        assertTrue(this.upper.focused);
        this.release(LEFT);
        assertFalse(this.upper.focused);
        this.press(LEFT);
        this.held.clear();
        this.input.dropLostPresses();
        assertFalse(this.upper.focused);
    }

    // Everything

    @Test
    void overlaysGetNothingWhileTheyAreInvisibleOrTakeNoInput() {
        for (String input : List.of("press", "scroll", "key", "type")) {
            this.lower.use(input);
            this.upper.use(input);
        }
        this.lowerSlot.visibleWhen(screen -> false);
        this.upperSlot.inputWhen(screen -> false);
        this.assertUnused();
        this.lowerSlot.visibleWhen(null);
        this.upperSlot.inputWhen(null);
        this.screen.set(null);
        this.assertUnused();
        assertEquals(List.of(), this.lower.calls);
        assertEquals(List.of(), this.upper.calls);
    }

    private void assertUnused() {
        assertFalse(this.press(LEFT));
        assertFalse(this.release(LEFT));
        assertFalse(this.input.scroll(0.0D, 0.0D, 0.0D, 1.0D));
        this.input.move(0.0D, 0.0D);
        assertFalse(this.pressKey(InputConstants.KEY_A, false));
        assertFalse(this.releaseKey(InputConstants.KEY_A));
        assertFalse(this.input.typeCharacter(new CharacterEvent('a')));
    }

    @Test
    void aBrokenOverlayDoesntStopTheOthers() {
        this.upper.onClick = () -> { throw new IllegalStateException("Expected"); };
        this.lower.use("press");
        assertTrue(this.press(LEFT));
        assertEquals(List.of("press"), this.lower.calls);
    }

    private boolean press(int button) {
        this.held.add(button);
        return this.input.pressButton(event(button));
    }

    private boolean drag(int button) {
        return this.input.drag(event(button), 1.0D, 1.0D);
    }

    private boolean release(int button) {
        this.held.remove(button);
        return this.input.releaseButton(event(button));
    }

    private boolean pressKey(int key, boolean repeat) {
        return this.input.pressKey(new KeyEvent(key, 0, 0, repeat));
    }

    private boolean releaseKey(int key) {
        return this.input.releaseKey(new KeyEvent(key, 0, 0, false));
    }

    private static MouseButtonEvent event(int button) {
        return new MouseButtonEvent(0.0D, 0.0D, new MouseButtonInfo(button, 0));
    }

}
