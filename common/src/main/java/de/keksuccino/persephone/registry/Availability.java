package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.text.Translations;
import de.keksuccino.persephone.threading.MainThread;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Where a {@link Configurable} works, like a placeholder or a condition. User interfaces show this, so nobody has to wonder why a placeholder is empty or a condition is never met.
 */
public enum Availability {

    /** In every screen and at any time. */
    EVERYWHERE,
    /** While the game loads after it got started. */
    GAME_LOADING,
    /** While the game loads its resources, also for the first time. */
    RESOURCES_RELOADING,
    /** In all worlds, no matter if they are local or on a server. */
    WORLD,
    /** Only in local worlds, also while they are open to LAN. */
    WORLD_SINGLEPLAYER,
    /** While the player is on a server, or in the LAN world of someone else. Dedicated servers themselves always count as this place too. */
    WORLD_MULTIPLAYER,
    /** While a world loads. */
    WORLD_LOADING,
    /** In a place that only the mod that added it knows. Previews never replace placeholders that only work there, because nobody else knows what that would do. */
    OTHER;

    @Nullable
    private static volatile Predicate<Availability> currentCheck;

    private final String localizationKey = "persephone.availability." + this.name().toLowerCase(Locale.ROOT);

    /**
     * A short text for small labels, like {@code In a world}.
     */
    @NotNull
    public String getDisplayName() {
        return Translations.getName(this.localizationKey + ".name", this.name().toLowerCase(Locale.ROOT));
    }

    /**
     * A sentence that explains why something doesn't work right now, like {@code Only works in a world.}
     */
    @Nullable
    public String getDescription() {
        return Translations.find(this.localizationKey + ".desc");
    }

    /**
     * If the game is in this place right now. Only for the main thread.
     */
    public boolean isCurrent() {
        if (this == EVERYWHERE) return true;
        if (this == OTHER) return false;
        Predicate<Availability> check = currentCheck;
        if (check != null) return check.test(this);
        // Dedicated servers always have their worlds, and never load anything that someone could see
        return MainThread.isClient() ? ClientState.isCurrent(this) : ((this == WORLD) || (this == WORLD_MULTIPLAYER));
    }

    /**
     * If the game is in at least one of these places right now. Only for the main thread.
     */
    public static boolean isAnyCurrent(@NotNull List<Availability> places) {
        for (Availability place : places) {
            if (place.isCurrent()) return true;
        }
        return false;
    }

    /**
     * For code that runs without a game, like tests. Doesn't change {@link #EVERYWHERE} and {@link #OTHER}. NULL asks the game again.
     */
    @ApiStatus.Internal
    public static void setCurrentCheck(@Nullable Predicate<Availability> check) {
        currentCheck = check;
    }

    /**
     * Its own class, so dedicated servers never load classes of the client.
     */
    private static final class ClientState {

        private static boolean isCurrent(@NotNull Availability place) {
            Minecraft minecraft = Minecraft.getInstance();
            boolean inWorld = (minecraft.level != null) && (minecraft.player != null);
            // Doesn't exist yet while Minecraft starts
            Gui gui = minecraft.gui;
            return switch (place) {
                case EVERYWHERE -> true;
                case GAME_LOADING -> !minecraft.isGameLoadFinished();
                case RESOURCES_RELOADING -> (gui != null) && (gui.overlay() instanceof LoadingOverlay);
                case WORLD -> inWorld;
                case WORLD_SINGLEPLAYER -> inWorld && minecraft.hasSingleplayerServer();
                case WORLD_MULTIPLAYER -> inWorld && !minecraft.hasSingleplayerServer();
                case WORLD_LOADING -> (gui != null) && isWorldLoadingScreen(gui.screen());
                case OTHER -> false;
            };
        }

        private static boolean isWorldLoadingScreen(@Nullable Screen screen) {
            return (screen instanceof LevelLoadingScreen) || (screen instanceof ProgressScreen);
        }

    }

}
