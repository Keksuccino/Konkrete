package de.keksuccino.persephone.window.cursor;

import com.mojang.blaze3d.platform.cursor.CursorType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.sdl.SDLMouse;
import java.lang.reflect.Constructor;
import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class MouseCursorsTest {

    private final CursorType first = createCursor("first");
    private final CursorType second = createCursor("second");

    MouseCursorsTest() throws ReflectiveOperationException {
    }

    @BeforeEach
    void clearSelection() {
        endFrame();
        MouseCursors.endTick();
        MouseCursors.endTick();
    }

    @Test
    void frameCursorOnlyLastsForOneFrame() {
        assertNull(endFrame());
        MouseCursors.selectForFrame(this.first);
        MouseCursors.selectForFrame(this.second);
        assertSame(this.second, endFrame());
        assertNull(endFrame());
    }

    @Test
    void tickCursorLastsUntilATickDoesNotSelectItAgain() {
        MouseCursors.selectForTick(this.first);
        MouseCursors.endTick();
        assertSame(this.first, endFrame());
        assertSame(this.first, endFrame());
        MouseCursors.selectForTick(this.first);
        MouseCursors.endTick();
        assertSame(this.first, endFrame());
        MouseCursors.endTick();
        assertNull(endFrame());
    }

    @Test
    void frameCursorWinsOverTickCursor() {
        MouseCursors.selectForFrame(this.first);
        MouseCursors.selectForTick(this.second);
        assertSame(this.first, endFrame());
        assertSame(this.second, endFrame());
    }

    @Test
    void everySystemCursorHasItsOwnConstant() {
        EnumSet<StandardCursor> found = EnumSet.noneOf(StandardCursor.class);
        for (int shape = 0; shape < SDLMouse.SDL_SYSTEM_CURSOR_COUNT; shape++) {
            found.add(StandardCursor.ofShape(shape));
        }
        assertEquals(EnumSet.allOf(StandardCursor.class), found);
        assertEquals(SDLMouse.SDL_SYSTEM_CURSOR_COUNT, found.size());
        assertSame(StandardCursor.ARROW, StandardCursor.of(CursorType.DEFAULT));
    }

    private static CursorType endFrame() {
        return MouseCursors.takeSelected(CursorType.DEFAULT);
    }

    /**
     * The normal way to create cursors needs SDL.
     */
    private static CursorType createCursor(String name) throws ReflectiveOperationException {
        Constructor<CursorType> constructor = CursorType.class.getDeclaredConstructor(String.class, long.class);
        constructor.setAccessible(true);
        return constructor.newInstance(name, 1L);
    }

}
