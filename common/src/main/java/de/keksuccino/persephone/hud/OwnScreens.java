package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.weave.HudWeaving;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out if the editor of a HUD mod could be open. Such editors show the real HUD of their mod and let the player drag things around. If Persephone moved them to another place in the meantime, the player
 * would have to click where nothing is.
 */
final class OwnScreens {

    @Nullable
    private static Class<?> lastScreenClass;
    /** NULL if no screen of a mod is open. */
    @Nullable
    private static String modId;

    private OwnScreens() {
    }

    static void update() {
        Screen screen = Minecraft.getInstance().gui.screen();
        Class<?> screenClass = (screen != null) ? screen.getClass() : null;
        if (screenClass == lastScreenClass) return;
        lastScreenClass = screenClass;
        // Chests and other machines of a mod have nothing to do with its HUD
        modId = ((screenClass == null) || (screen instanceof AbstractContainerScreen<?>)) ? null : HudWeaving.getModOfClass(screenClass);
    }

    /**
     * True if the changes of a part don't apply right now, because a screen of its mod is open.
     */
    static boolean isShowingEditorOf(@NotNull PartState state) {
        // Parts from HudParts.add have nothing to do with an editor of their mod, and Minecraft has none
        HudPart.Origin origin = state.origin;
        return (modId != null) && (origin != HudPart.Origin.ADDED) && (origin != HudPart.Origin.VANILLA) && modId.equals(state.part.getDrawingModId());
    }

}
