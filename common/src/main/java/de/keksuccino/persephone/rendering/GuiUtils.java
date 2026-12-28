package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinGui;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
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
     * Unlike {@code Minecraft.getInstance().gui.screen()}, this also works while the game still starts. Resizing the window can run code of mods before {@link Minecraft#gui} exists.
     */
    @Nullable
    public static Screen getScreen() {
        Gui gui = Minecraft.getInstance().gui;
        return (gui != null) ? gui.screen() : null;
    }

    /**
     * The overlay on top of the screen, like the loading screen. Also works while the game still starts, see {@link #getScreen()}.
     */
    @Nullable
    public static Overlay getOverlay() {
        Gui gui = Minecraft.getInstance().gui;
        return (gui != null) ? gui.overlay() : null;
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
     * Only changes which screen is the open one. Skips everything {@link Gui#setScreen(Screen)} does, so the old screen doesn't get closed and the new one doesn't get initialized.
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
