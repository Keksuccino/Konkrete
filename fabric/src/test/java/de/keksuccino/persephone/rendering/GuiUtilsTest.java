package de.keksuccino.persephone.rendering;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GuiUtilsTest {

    private final AtomicReference<String> current = new AtomicReference<>("old");
    private final List<String> opened = new ArrayList<>();

    @Test
    void screenStaysOpenIfNothingFails() {
        this.open("new", null, null);
        assertEquals(List.of("new"), this.opened);
    }

    @Test
    void failingScreenGetsReplacedWithTheOldOne() {
        RuntimeException failure = new IllegalStateException("Expected");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> this.open("new", failure, null)));
        assertEquals("old", this.current.get());
    }

    @Test
    void failingScreenGetsClosedIfNoneWasOpen() {
        this.current.set(null);
        assertThrows(IllegalStateException.class, () -> this.open("new", new IllegalStateException("Expected"), null));
        assertEquals(Arrays.asList("new", null), this.opened);
    }

    @Test
    void failureWhileGoingBackDoesNotHideTheFirstOne() {
        RuntimeException failure = new IllegalStateException("Expected");
        RuntimeException restoreFailure = new IllegalArgumentException("Expected");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> this.open("new", failure, restoreFailure)));
        assertArrayEquals(new Throwable[] {restoreFailure}, failure.getSuppressed());
    }

    @Test
    void findsNoScreenAndOverlayWhileTheGameStillStarts() throws ReflectiveOperationException {
        withMinecraft(allocate(Minecraft.class), () -> {
            assertNull(GuiUtils.getScreen());
            assertNull(GuiUtils.getOverlay());
        });
    }

    @Test
    void findsOpenScreenAndOverlay() throws ReflectiveOperationException {
        Screen screen = allocate(GenericMessageScreen.class);
        Overlay overlay = allocate(LoadingOverlay.class);
        Gui gui = allocate(Gui.class);
        setField(Gui.class, "screen", gui, screen);
        setField(Gui.class, "overlay", gui, overlay);
        Minecraft minecraft = allocate(Minecraft.class);
        setField(Minecraft.class, "gui", minecraft, gui);
        withMinecraft(minecraft, () -> {
            assertSame(screen, GuiUtils.getScreen());
            assertSame(overlay, GuiUtils.getOverlay());
        });
    }

    @Test
    void readsTitlesOfAllKinds() throws ReflectiveOperationException {
        Screen screen = allocate(GenericMessageScreen.class);
        assertEquals(Component.empty(), GuiUtils.getScreenTitle(screen));
        assertNull(GuiUtils.getScreenTitleKey(screen));
        setField(Screen.class, "title", screen, Component.literal("menu.game"));
        assertNull(GuiUtils.getScreenTitleKey(screen));
        setField(Screen.class, "title", screen, Component.translatable("menu.game"));
        assertEquals("menu.game", GuiUtils.getScreenTitleKey(screen));
    }

    private void open(String screen, RuntimeException failure, RuntimeException restoreFailure) {
        GuiUtils.setScreenOrRestore(screen, this.current::get, newScreen -> {
            this.current.set(newScreen);
            this.opened.add(newScreen);
            RuntimeException ex = screen.equals(newScreen) ? failure : restoreFailure;
            if (ex != null) throw ex;
        });
    }

    /**
     * Skips the constructor, so {@link Minecraft#gui} is still NULL, like while the game starts.
     */
    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(((Unsafe)unsafe.get(null)).allocateInstance(type));
    }

    private static void setField(Class<?> owner, String name, Object target, Object value) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void withMinecraft(Minecraft minecraft, Runnable test) throws ReflectiveOperationException {
        Field instance = Minecraft.class.getDeclaredField("instance");
        instance.setAccessible(true);
        Object previous = instance.get(null);
        instance.set(null, minecraft);
        try {
            test.run();
        } finally {
            instance.set(null, previous);
        }
    }

}
