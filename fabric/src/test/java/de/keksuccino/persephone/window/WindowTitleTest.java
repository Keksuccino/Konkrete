package de.keksuccino.persephone.window;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WindowTitleTest {

    private static final String VANILLA = "Vanilla";

    private final List<WindowTitle.Handle> handles = new ArrayList<>();

    @AfterEach
    void removeTitles() {
        this.handles.forEach(WindowTitle.Handle::remove);
        WindowTitle.apply(VANILLA);
    }

    @Test
    void newestTitleWinsUntilItGetsRemoved() {
        assertEquals(VANILLA, WindowTitle.apply(VANILLA));
        WindowTitle.Handle first = this.set(() -> "first");
        WindowTitle.Handle second = this.set(() -> "second");
        this.set(() -> "third").remove();
        assertEquals("second", WindowTitle.apply(VANILLA));
        second.remove();
        assertEquals("first", WindowTitle.apply(VANILLA));
        first.remove();
        assertEquals(VANILLA, WindowTitle.apply(VANILLA));
    }

    @Test
    void titlesWithoutTextLetTheNextOlderOneThrough() {
        this.set(() -> "older");
        AtomicReference<String> newer = new AtomicReference<>();
        this.set(newer::get);
        assertEquals("older", WindowTitle.apply(VANILLA));
        newer.set("§a \n");
        assertEquals("older", WindowTitle.apply(VANILLA));
        newer.set("newer");
        assertEquals("newer", WindowTitle.apply(VANILLA));
    }

    @Test
    void failingTitlesLetTheNextOlderOneThrough() {
        this.set(() -> { throw new IllegalStateException("Expected"); });
        assertEquals(VANILLA, WindowTitle.apply(VANILLA));
    }

    @Test
    void titleOnlyNeedsAnUpdateWhenItsTextChanged() {
        AtomicReference<String> text = new AtomicReference<>("v1");
        WindowTitle.Handle handle = this.set(text::get);
        assertTrue(WindowTitle.updateCustomTitle());
        // Even if the game never asks for the new title, because another mod replaces it
        assertFalse(WindowTitle.updateCustomTitle());
        text.set("§cv1");
        assertFalse(WindowTitle.updateCustomTitle());
        text.set("v2");
        assertTrue(WindowTitle.updateCustomTitle());
        handle.remove();
        assertTrue(WindowTitle.updateCustomTitle());
        assertFalse(WindowTitle.updateCustomTitle());
    }

    @Test
    void titleCanContainTheCurrentOneOfVanilla() {
        this.set(() -> WindowTitle.getVanilla() + "!");
        assertEquals("Vanilla!", WindowTitle.apply(VANILLA));
        assertEquals("Vanilla - Singleplayer!", WindowTitle.apply("Vanilla - Singleplayer"));
    }

    @Test
    void titleBecomesPlainTextOnOneLine() {
        this.set(() -> "§6R&D Pack\r\n&a§lv1\nbeta");
        assertEquals("R&D Pack &av1 beta", WindowTitle.apply(VANILLA));
    }

    private WindowTitle.Handle set(Supplier<String> title) {
        WindowTitle.Handle handle = WindowTitle.set(title);
        this.handles.add(handle);
        return handle;
    }

}
