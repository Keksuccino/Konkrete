package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.rendering.GuiUtils;
import de.keksuccino.persephone.text.FormattingCodes;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Supplier;

/**
 * Events about screens. They happen right after the game switched to the other screen, and before it shows up. So listeners can open another one, and nobody ever sees the first one.
 *
 * <ul>
 *     <li>If a screen replaces another one, {@link #CLOSED} comes first, but the new screen is already open at this point.</li>
 *     <li>Listeners get all changes in the right order, also if one of them opens another screen. Then the others first get told about the current change, and after that, all of them get told about the new one.</li>
 *     <li>A screen that already got replaced before listeners could get told about it is no event, for example if a listener of {@link #CLOSED} opens another one.</li>
 *     <li>Opening the screen that is already open is no event.</li>
 * </ul>
 *
 * <p>The game also opens screens in the middle of other things, for example while it joins or leaves a world. So listeners can open screens right away, but joining or leaving something has to wait until the game is done, with
 * {@link de.keksuccino.persephone.threading.ClientExecutor#TICK_START}.</p>
 */
public final class ScreenEvents {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Replacing a screen is two events. */
    private static final int MAX_EVENTS_PER_CHANGE = 64;

    private static final Parameter SCREEN_CLASS = SharedVariables.builder("screen_class", ParameterType.TEXT).example("net.minecraft.client.gui.screens.TitleScreen").build();
    private static final Parameter SCREEN_TITLE = SharedVariables.builder("screen_title", ParameterType.TEXT).example("Options").optional().build();

    /**
     * A screen opened and is ready to use, so it already has its widgets.
     */
    public static final EventType<Screen> OPENED = builder("screen_opened").legacyIdentifiers("screen_open").build();

    /**
     * A screen closed, because the player is done with it or because another one opened.
     */
    public static final EventType<Screen> CLOSED = builder("screen_closed").legacyIdentifiers("screen_close").build();

    /** The open screen that listeners got told about last. Always up to date, also without listeners, so new ones don't get told about a screen that is already open. */
    @Nullable
    private static Screen knownScreen;
    private static boolean updating = false;

    private ScreenEvents() {
    }

    static void registerAll() {
        ClientEvents.register(OPENED, CLOSED);
    }

    @NotNull
    private static EventType.Builder<Screen> builder(@NotNull String id) {
        return ClientEvents.<Screen>builder(id, Category.GUI, Availability.EVERYWHERE)
                .variable(SCREEN_CLASS, screen -> screen.getClass().getName())
                .variable(SCREEN_TITLE, screen -> FormattingCodes.removeCodes(GuiUtils.getScreenTitle(screen).getString()));
    }

    /**
     * Gets called by the game after everything that could have changed the open screen, never call this yourself.
     */
    @ApiStatus.Internal
    public static void onScreenChange(@NotNull Gui gui) {
        update(gui::screen);
    }

    /**
     * Compares the open screen with the last known one and not with what the game wanted to open, because screens and listeners can open other ones in the meantime.
     *
     * @param openScreen Returns NULL if no screen is open.
     */
    static void update(@NotNull Supplier<Screen> openScreen) {
        // A listener opened another screen. The call that runs this listener right now goes on with it when all listeners are done.
        if (updating) return;
        updating = true;
        try {
            for (int i = 0; i < MAX_EVENTS_PER_CHANGE; i++) {
                Screen known = knownScreen;
                Screen current = openScreen.get();
                if (current == known) return;
                // The new screen follows in the next round, if it's still open then
                knownScreen = (known != null) ? null : current;
                if (known != null) {
                    CLOSED.fire(known);
                } else {
                    OPENED.fire(current);
                }
            }
            // Without a limit, two setups that always replace the screen of each other would freeze the game
            knownScreen = openScreen.get();
            LOGGER.error("[PERSEPHONE] The events '{}' and '{}' got stopped, because their listeners open other screens again and again!", CLOSED.getIdentifier(), OPENED.getIdentifier());
        } finally {
            updating = false;
        }
    }

}
