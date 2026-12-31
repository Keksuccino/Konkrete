package de.keksuccino.persephone.rendering.overlay;

import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Screens and overlays that remember what happens to them.
 */
final class TestOverlays {

    private TestOverlays() {
    }

    @NotNull
    static Identifier id(@NotNull String name) {
        return Identifier.fromNamespaceAndPath("test", name);
    }

    @NotNull
    static TestScreen createScreen() {
        return TestInstances.allocate(TestScreen.class);
    }

    static final class TestScreen extends Screen {

        int clearedFocus;

        private TestScreen() {
            super(Component.empty());
        }

        @Override
        public void clearFocus() {
            this.clearedFocus++;
        }

    }

    /**
     * Gets every input, but only uses the ones in {@link #used}.
     */
    static class TestOverlay implements Renderable, GuiEventListener, TickableOverlay {

        final List<String> calls = new ArrayList<>();
        final Set<String> used = new HashSet<>();
        Runnable onClick = () -> {};
        boolean focused;
        boolean typing;
        boolean hovered;
        int ticks;

        @NotNull
        TestOverlay use(@NotNull String... inputs) {
            this.used.addAll(List.of(inputs));
            return this;
        }

        private boolean call(@NotNull String input) {
            this.calls.add(input);
            return this.used.contains(input.split(" ")[0]);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics) {
        }

        @Override
        public void tick() {
            this.ticks++;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            boolean used = this.call(doubleClick ? "press double" : "press");
            this.onClick.run();
            return used;
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) {
            return this.call("release");
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
            return this.call("drag");
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
            return this.call("scroll");
        }

        @Override
        public void mouseMoved(double mouseX, double mouseY) {
            this.call("move");
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            return this.call("key");
        }

        @Override
        public boolean keyReleased(KeyEvent event) {
            return this.call("keyRelease");
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            return this.call("type");
        }

        @Override
        public boolean preeditUpdated(@Nullable PreeditEvent event) {
            return this.call("preedit");
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return this.hovered;
        }

        @Override
        public void setFocused(boolean focused) {
            this.focused = focused;
        }

        @Override
        public boolean isFocused() {
            return this.focused;
        }

        @Override
        public boolean capturesInput() {
            return this.focused && this.typing;
        }

    }

}
