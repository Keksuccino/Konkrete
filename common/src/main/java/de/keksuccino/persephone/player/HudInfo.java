package de.keksuccino.persephone.player;

import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinBossHealthOverlay;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinHud;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinSpectatorGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.gui.spectator.SpectatorMenu;
import net.minecraft.client.gui.spectator.SpectatorMenuItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Collection;
import java.util.Collections;

/**
 * What the HUD of the game shows right now. Only works in the main thread of the client. All times are in ticks and go down to 0.
 */
public final class HudInfo {

    private static final double HIGHLIGHT_TICKS = 40.0D;

    private HudInfo() {
    }

    /**
     * @return The last message above the hotbar. The game keeps it after it disappeared, so check {@link #getActionBarTicks()} too. NULL if there was none yet.
     */
    @Nullable
    public static Component getActionBarMessage() {
        return accessor().get_overlayMessageString_Persephone();
    }

    /**
     * @return How long the message above the hotbar is still visible.
     */
    public static int getActionBarTicks() {
        return accessor().get_overlayMessageTime_Persephone();
    }

    /**
     * @return The big text in the center of the screen, or NULL if there is none.
     */
    @Nullable
    public static Component getTitle() {
        return accessor().get_title_Persephone();
    }

    /**
     * @return The text below the title. Servers can send it before the title, so it can exist while there is no title, but isn't visible then. NULL if there is none.
     */
    @Nullable
    public static Component getSubtitle() {
        return accessor().get_subtitle_Persephone();
    }

    /**
     * @return How long the title is still visible.
     */
    public static int getTitleTicks() {
        return accessor().get_titleTime_Persephone();
    }

    /**
     * @return All boss bars, starting with the top one. Shows changes of the game, and can't get changed.
     */
    @NotNull
    public static Collection<LerpingBossEvent> getBossBars() {
        // The game keeps them in a LinkedHashMap, so they are in the right order
        return Collections.unmodifiableCollection(((AccessorMixinBossHealthOverlay) hud().getBossOverlay()).get_events_Persephone().values());
    }

    /**
     * @param index 0 for the top one.
     * @return NULL if there is no such boss bar.
     */
    @Nullable
    public static LerpingBossEvent getBossBar(int index) {
        if (index < 0) return null;
        for (LerpingBossEvent bossBar : getBossBars()) {
            if (index-- == 0) return bossBar;
        }
        return null;
    }

    /**
     * @return How long the name of the selected item above the hotbar is still visible. For spectators, it's the full time as long as their menu is visible, and 0 otherwise.
     */
    public static int getHighlightedItemTicks() {
        Minecraft minecraft = Minecraft.getInstance();
        if ((minecraft.player == null) || !minecraft.player.isSpectator()) return accessor().get_toolHighlightTimer_Persephone();
        return (getSpectatorMenuAlpha() > 0.0F) ? (int) (HIGHLIGHT_TICKS * minecraft.options.notificationDisplayTime().get()) : 0;
    }

    /**
     * @return The item whose name the HUD shows above the hotbar, see {@link #getHighlightedItemTicks()}. Empty if the player holds nothing.
     */
    @NotNull
    public static ItemStack getHighlightedItem() {
        return accessor().get_lastToolHighlight_Persephone();
    }

    /**
     * @return The text of the menu that spectators can open with their hotbar keys, which is the name of the selected entry or a hint. NULL if the menu is not open.
     */
    @Nullable
    public static Component getSpectatorMenuText() {
        SpectatorMenu menu = ((AccessorMixinSpectatorGui) hud().getSpectatorGui()).get_menu_Persephone();
        if (menu == null) return null;
        SpectatorMenuItem item = menu.getSelectedItem();
        return (item == SpectatorMenu.EMPTY_SLOT) ? menu.getSelectedCategory().getPrompt() : item.getName();
    }

    /**
     * @return How visible the menu of spectators is, from 0 to 1. Fades out some seconds after the last key press.
     */
    public static float getSpectatorMenuAlpha() {
        return ((AccessorMixinSpectatorGui) hud().getSpectatorGui()).invoke_getHotbarAlpha_Persephone();
    }

    @NotNull
    private static Hud hud() {
        return Minecraft.getInstance().gui.hud;
    }

    @NotNull
    private static AccessorMixinHud accessor() {
        return (AccessorMixinHud) hud();
    }

}
