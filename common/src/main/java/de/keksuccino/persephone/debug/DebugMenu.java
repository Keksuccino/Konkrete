package de.keksuccino.persephone.debug;

import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.rendering.widget.UniqueWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * The menu for trying out the features of Persephone in the running game. Only exists in development environments, where the title screen has a button for it.
 */
public final class DebugMenu {

    /** Identifies the button in the title screen, see {@link UniqueWidget}. */
    public static final String BUTTON_IDENTIFIER = "persephone.debug_menu";

    private DebugMenu() {
    }

    public static boolean isAvailable() {
        return Services.PLATFORM.isDevelopmentEnvironment();
    }

    /**
     * Creates the button that opens the menu. {@link TitleScreenButtonPlacement} decides where it goes.
     */
    @NotNull
    public static AbstractWidget createButton(@NotNull Screen parent) {
        Button button = Button.builder(Component.translatable("persephone.debug.title"), ignored -> Minecraft.getInstance().gui.setScreen(new DebugMenuScreen(parent))).build();
        return ((UniqueWidget) button).setWidgetIdentifier_Persephone(BUTTON_IDENTIFIER);
    }

}
