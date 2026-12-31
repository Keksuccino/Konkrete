package de.keksuccino.persephone.rendering.overlay;

import de.keksuccino.persephone.rendering.GuiUtils;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Shows things above all screens, like a toolbar, windows or a notification. They don't belong to a screen, so they stay when the user opens another one. Without an open screen, for example while the
 * player walks around in a world, they are invisible. Only exists on the client.
 *
 * <p>Every overlay is in an {@link OverlaySlot}, which has a fixed place in the order of all overlays and decides when the overlay shows up:</p>
 *
 * <pre>{@code
 * OverlaySlot clock = ScreenOverlays.addOnTop(Identifier.fromNamespaceAndPath("mymod", "clock"))
 *         .visibleWhen(screen -> screen instanceof PauseScreen)
 *         .setOverlay(graphics -> graphics.text(Minecraft.getInstance().font, getTime(), graphics.guiWidth() - 40, 5, -1));
 * // Later, when it's not needed anymore
 * clock.remove();
 * }</pre>
 *
 * <p>Every {@link net.minecraft.client.gui.components.Renderable} can be an overlay. It has no size and nothing tells it when the window changes, so it should calculate its position every time it gets
 * drawn. There are three more interfaces it can implement:</p>
 * <ul>
 *     <li>{@link net.minecraft.client.gui.components.events.GuiEventListener} for input. The top overlay gets it first, and as soon as one of them returns TRUE, everything below doesn't get it anymore,
 *     also not the screen.</li>
 *     <li>{@link TickableOverlay} for everything that has to run in every tick.</li>
 *     <li>{@link net.minecraft.client.gui.components.Updatable} of vanilla for everything that has to run in every frame right before the overlay gets drawn. Lists need it to light up their entries, so
 *     pass the call on to them.</li>
 * </ul>
 *
 * <p><b>Overlays get all keys, also while the user types into a text field of the screen.</b> Check {@link net.minecraft.client.gui.screens.Screen#isInputCaptured()} before using one as a hotkey.</p>
 *
 * <p><b>Buttons, text fields and other widgets</b> need a container around them, which only passes keys on to the widget that has the focus. A button without a container would get pressed by every press of
 * the space bar:</p>
 *
 * <pre>{@code
 * public class Toolbar extends AbstractContainerEventHandler implements Renderable {
 *
 *     // The font of Minecraft doesn't exist yet while mods load, so create the toolbar later, for example when the first screen opens
 *     private final List<AbstractWidget> widgets = List.of(...);
 *
 *     public List<AbstractWidget> children() {
 *         return this.widgets;
 *     }
 *
 *     public void extractRenderState(GuiGraphicsExtractor graphics) {
 *         for (AbstractWidget widget : this.widgets) widget.extractRenderState(graphics);
 *     }
 *
 *     public boolean isMouseOver(double mouseX, double mouseY) {
 *         return this.getChildAt(mouseX, mouseY).isPresent();
 *     }
 *
 * }
 * }</pre>
 *
 * <p>If the overlay also has a background, {@code isMouseOver} has to be TRUE for all of it, and {@code mouseClicked} and {@code mouseScrolled} have to return TRUE there too. Otherwise, clicks on the
 * background go to the screen below it.</p>
 *
 * <p>This is how input works in detail:</p>
 * <ul>
 *     <li><b>Mouse buttons:</b> The overlay that uses a press also gets all drags and the release of that button, even if the mouse isn't over it anymore or another screen opened. All other presses
 *     stay with the screen until the end.</li>
 *     <li><b>Missing releases:</b> Nobody gets the rest of a press if the overlay left its slot, if the window lost its focus, or if the game threw it away while it left a world. So forget old drags at
 *     the start of every {@code mouseClicked}. Things that follow the mouse without drag events should ask {@link de.keksuccino.persephone.input.MouseInput#isDown(int)} if the button is still held.</li>
 *     <li><b>Hovering:</b> If {@code isMouseOver} is TRUE, everything below the overlay gets drawn as if there was no mouse, so buttons in there don't light up. Only things that the user drags right now
 *     still see it. Screens that ask Minecraft for the position of the mouse on their own don't notice this, so in an inventory, the keys for the hotbar still work for a slot below the overlay.</li>
 *     <li><b>Focus:</b> Either the screen or one overlay has it. A click on a widget moves it there. Widgets that should leave it where it is, like a button that is made for the chat screen, return FALSE
 *     in {@code shouldTakeFocusAfterInteraction}. Overlays also lose it when another screen opens, or when the user goes through the widgets of the screen with Tab or the arrow keys, which never reach
 *     the widgets of an overlay.</li>
 *     <li><b>Typing:</b> While a text field of an overlay is active, nothing below the overlay gets any keys, so typing an E doesn't close the inventory. Only Escape still works there. Own text fields
 *     have to return TRUE in {@code capturesInput} for that.</li>
 *     <li><b>Releasing keys:</b> The release of a key goes to the screen if the screen got its press, no matter what overlays return for it.</li>
 *     <li><b>Fullscreen and screenshots:</b> Overlays never get the keys for these, so they always work.</li>
 * </ul>
 *
 * <p>An overlay that fails while it handles input or a tick never stops the other ones, and only its first failure gets logged. If one of its rules fails, it counts as FALSE. If it fails while it gets
 * drawn, the game crashes, like it does for screens, and the crash report contains the ID of the slot.</p>
 *
 * <p>Slots can get added and filled for the first time in every thread, for example while mods load. Everything after that has to happen in the main thread.</p>
 *
 * <p>Don't confuse them with the {@link net.minecraft.client.gui.screens.Overlay} of Minecraft, which is something like the loading screen. While there is one, all overlays are invisible.</p>
 */
public final class ScreenOverlays {

    /**
     * Overlays get their input through {@link de.keksuccino.persephone.input.InputHooks}, as {@code before} listener with this priority. Listeners with a higher one see the input before all overlays
     * and can take it away from them. Listeners with a lower one, which includes the default, only get what no overlay used.
     */
    public static final int INPUT_PRIORITY = 1000;

    static final OverlayStack STACK = new OverlayStack(ScreenOverlays::getOpenScreen, ReservedOverlaySlots.getAll());

    private ScreenOverlays() {
    }

    /**
     * Adds an empty slot above all existing ones, which includes the ones for the menus and tooltips of FancyMenu, see {@link ReservedOverlaySlots}.
     *
     * @param id Has to be unique. Other mods can find the slot with it, and it shows up in crash reports.
     * @throws IllegalArgumentException If there already is a slot with this ID.
     */
    @NotNull
    public static OverlaySlot addOnTop(@NotNull Identifier id) {
        return STACK.add(id, slots -> slots.size());
    }

    /**
     * Adds an empty slot below all existing ones, but still above the screen.
     *
     * @param id Has to be unique. Other mods can find the slot with it, and it shows up in crash reports.
     * @throws IllegalArgumentException If there already is a slot with this ID.
     */
    @NotNull
    public static OverlaySlot addAtBottom(@NotNull Identifier id) {
        return STACK.add(id, slots -> 0);
    }

    /**
     * Adds an empty slot right above another one.
     *
     * @param id Has to be unique. Other mods can find the slot with it, and it shows up in crash reports.
     * @throws IllegalArgumentException If there already is a slot with this ID, or if the other slot got removed.
     */
    @NotNull
    public static OverlaySlot addAbove(@NotNull OverlaySlot other, @NotNull Identifier id) {
        return STACK.add(id, slots -> OverlayStack.indexOf(slots, other) + 1);
    }

    /**
     * Adds an empty slot right below another one.
     *
     * @param id Has to be unique. Other mods can find the slot with it, and it shows up in crash reports.
     * @throws IllegalArgumentException If there already is a slot with this ID, or if the other slot got removed.
     */
    @NotNull
    public static OverlaySlot addBelow(@NotNull OverlaySlot other, @NotNull Identifier id) {
        return STACK.add(id, slots -> OverlayStack.indexOf(slots, other));
    }

    @Nullable
    public static OverlaySlot get(@NotNull Identifier id) {
        return STACK.get(id);
    }

    /**
     * Returns all slots from the bottom one to the top one, also the empty ones. The list never changes, so get a new one to see changes.
     */
    @NotNull
    public static List<OverlaySlot> getAll() {
        return STACK.getSlots();
    }

    @Nullable
    private static Screen getOpenScreen() {
        return (GuiUtils.getOverlay() == null) ? GuiUtils.getScreen() : null;
    }

}
