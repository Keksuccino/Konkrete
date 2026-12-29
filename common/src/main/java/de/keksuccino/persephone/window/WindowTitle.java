package de.keksuccino.persephone.window;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.text.FormattingCodes;
import de.keksuccino.persephone.text.TextLines;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * The title of the game window.
 *
 * <pre>{@code
 * WindowTitle.Handle title = WindowTitle.set(() -> WindowTitle.getVanilla() + " - Level " + getLevel());
 * // Later, to go back to the title from before
 * title.remove();
 * }</pre>
 *
 * <p>Every title stays until its handle gets removed. So don't set a new one every time the text changes, use a single supplier for that.</p>
 *
 * <p>If multiple mods set a title, the window shows the newest one that has text. Without any, it shows the title of vanilla.
 * Titles are plain text, so formatting codes get removed, and line breaks become spaces.</p>
 *
 * <p>Titles can get set and removed from every thread and at any time. The window shows the change after the next tick.</p>
 */
public final class WindowTitle {

    private static final Logger LOGGER = LogManager.getLogger();
    /** The newest title comes first. */
    private static final List<Handle> HANDLES = new CopyOnWriteArrayList<>();

    private static volatile String vanillaTitle = "Minecraft";
    /** NULL while the window shows the title of vanilla. */
    @Nullable private static String customTitle;

    static {
        ClientHooks.TICK_END.register(WindowTitle::tick);
    }

    private WindowTitle() {
    }

    /**
     * Sets a title that always stays the same. Titles that change over time need {@link #set(Supplier)}.
     *
     * <p>Every call adds another title on top of the older ones, and never replaces them. So call this once and remove the old handle before setting another title.</p>
     *
     * @param title If this is blank, the window shows the next older title.
     * @return The title stays until {@link Handle#remove()} gets called.
     */
    @NotNull
    public static Handle set(@NotNull String title) {
        Objects.requireNonNull(title);
        return set(() -> title);
    }

    /**
     * Sets a title that can change over time. Only call this once and not for every change, because every call adds another title on top of the older ones, and never replaces them.
     *
     * @param title Gets asked in the main thread in every tick, so it should be fast. The first time can be before the window and most parts of the game exist.
     *              While it returns NULL or blank text, the window shows the next older title.
     * @return The title stays until {@link Handle#remove()} gets called.
     */
    @NotNull
    public static Handle set(@NotNull Supplier<String> title) {
        Handle handle = new Handle(title);
        HANDLES.addFirst(handle);
        return handle;
    }

    /**
     * The title that vanilla would show right now, also if a mod set its own one.
     */
    @NotNull
    public static String getVanilla() {
        return vanillaTitle;
    }

    /**
     * Gets called by the game every time it builds its title, never call this yourself.
     */
    @ApiStatus.Internal
    @NotNull
    public static String apply(@NotNull String vanilla) {
        // Has to come first, because titles can contain the one of vanilla
        vanillaTitle = vanilla;
        customTitle = findCustomTitle();
        return (customTitle != null) ? customTitle : vanilla;
    }

    private static void tick() {
        if (updateCustomTitle()) Minecraft.getInstance().updateTitle();
    }

    /**
     * Remembers the new title right away, because {@link #apply(String)} doesn't get called if another mod replaces the whole title. Otherwise, the title would get updated in every tick then.
     *
     * @return If the title of the window has to change.
     */
    static boolean updateCustomTitle() {
        String title = findCustomTitle();
        if (Objects.equals(title, customTitle)) return false;
        customTitle = title;
        return true;
    }

    @Nullable
    private static String findCustomTitle() {
        for (Handle handle : HANDLES) {
            String title = handle.getTitle();
            if (title != null) return title;
        }
        return null;
    }

    /**
     * A title that got set with {@link WindowTitle}. Keep it, because {@link #remove()} is the only way to get rid of the title again.
     */
    public static final class Handle {

        private final Supplier<String> supplier;
        @Nullable private String lastText;
        @Nullable private String lastTitle;
        private boolean failed;

        private Handle(@NotNull Supplier<String> supplier) {
            this.supplier = Objects.requireNonNull(supplier);
        }

        /**
         * Removes the title. The window then shows the next older one, or the one of vanilla if there is none. Does nothing if it's already removed.
         */
        public void remove() {
            HANDLES.remove(this);
        }

        /**
         * @return NULL if there is nothing to show.
         */
        @Nullable
        private String getTitle() {
            String text = null;
            try {
                text = this.supplier.get();
                this.failed = false;
            } catch (Exception | LinkageError ex) {
                if (!this.failed) LOGGER.error("[PERSEPHONE] Failed to get a window title!", ex);
                this.failed = true;
            }
            // Most titles stay the same for a long time, so this skips the cleaning in nearly every tick
            if (!Objects.equals(text, this.lastText)) {
                this.lastText = text;
                String title = (text != null) ? TextLines.toSingleLine(FormattingCodes.removeCodes(text)) : "";
                this.lastTitle = title.isEmpty() ? null : title;
            }
            return this.lastTitle;
        }

    }

}
