package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinAbstractContainerScreen;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinGui;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Works with the open screen and overlay.
 */
public final class GuiUtils {

    private GuiUtils() {
    }

    /**
     * The screen that is open right now. NULL if there is none, like while the player plays, or if the game is still starting.
     *
     * <p>Use this instead of {@code Minecraft.getInstance().gui.screen()} in code that can run very early, for example when the window gets resized. {@link Minecraft#gui} can still be NULL there,
     * which would crash the game.</p>
     */
    @Nullable
    public static Screen getScreen() {
        Gui gui = Minecraft.getInstance().gui;
        return (gui != null) ? gui.screen() : null;
    }

    /**
     * The overlay on top of the screen, like the loading screen. NULL if there is none, or if the game is still starting and {@link Minecraft#gui} doesn't exist yet.
     */
    @Nullable
    public static Overlay getOverlay() {
        Gui gui = Minecraft.getInstance().gui;
        return (gui != null) ? gui.overlay() : null;
    }

    /**
     * The slot under the mouse in the open inventory, chest or similar screen. NULL if there is none. Empty slots count too, so ask {@link Slot#hasItem()} if there has to be an item.
     */
    @Nullable
    public static Slot getHoveredSlot() {
        if (!(getScreen() instanceof AbstractContainerScreen<?> screen)) return null;
        SlotWidget slot = ((AccessorMixinAbstractContainerScreen) screen).invoke_getHoveredSlot_Persephone();
        return (slot != null) ? slot.slot() : null;
    }

    /**
     * Opens the screen and goes back to the current one if that fails. Vanilla would keep the broken screen open. The exception still gets thrown after that.
     */
    public static void setScreenOrRestore(@Nullable Screen screen) {
        setScreenOrRestore(screen, GuiUtils::getScreen, Minecraft.getInstance().gui::setScreen);
    }

    static <T> void setScreenOrRestore(@Nullable T screen, @NotNull Supplier<T> screenGetter, @NotNull Consumer<T> screenSetter) {
        T previousScreen = screenGetter.get();
        try {
            screenSetter.accept(screen);
        } catch (RuntimeException | Error ex) {
            if (screenGetter.get() != previousScreen) {
                try {
                    screenSetter.accept(previousScreen);
                } catch (RuntimeException | Error restoreEx) {
                    ex.addSuppressed(restoreEx);
                }
            }
            throw ex;
        }
    }

    /**
     * Swaps the open screen without anything else noticing it. This is only for code that shows a screen for a moment and then puts the old one back, and both have to be initialized already.
     * Everything else has to use {@link Gui#setScreen(Screen)} or {@link #setScreenOrRestore(Screen)}.
     *
     * <p>Nothing of what {@code setScreen} does happens here. The old screen doesn't get closed. A new screen stays empty, because it doesn't get initialized, so it has no size and no widgets. The
     * mouse doesn't get released for a screen, or grabbed again if there is none.</p>
     */
    public static void setScreenDirect(@Nullable Screen screen) {
        ((AccessorMixinGui)Minecraft.getInstance().gui).set_screen_Persephone(screen);
    }

    /**
     * Never returns NULL, unlike {@link Screen#getTitle()} for screens of some mods.
     */
    @NotNull
    public static Component getScreenTitle(@NotNull Screen screen) {
        Component title = screen.getTitle();
        return (title != null) ? title : Component.empty();
    }

    /**
     * @return The translation key of the title, or NULL if the title isn't localized.
     */
    @Nullable
    public static String getScreenTitleKey(@NotNull Screen screen) {
        return (getScreenTitle(screen).getContents() instanceof TranslatableContents contents) ? contents.getKey() : null;
    }

    /**
     * Has to get called before the screen gets initialized, because many screens create a widget for their title then, which keeps the old one.
     */
    public static void setScreenTitle(@NotNull Screen screen, @NotNull Component title) {
        ((AccessorMixinScreen)screen).set_title_Persephone(title);
    }

}
