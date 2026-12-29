package de.keksuccino.persephone.placeholder.placeholders.client;

import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinLevelLoadingScreen;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinProgressScreen;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How far the current loading screen is, in percent.
 */
public final class WorldLoadProgressPlaceholder extends BuiltInPlaceholder {

    public WorldLoadProgressPlaceholder() {
        super("world_load_progress", Category.WORLD, PlaceholderAvailability.WORLD_LOADING);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        // NULL while the game still starts
        Gui gui = Minecraft.getInstance().gui;
        return String.valueOf(getProgress((gui != null) ? gui.screen() : null));
    }

    private static int getProgress(@Nullable Screen screen) {
        if (screen instanceof ProgressScreen) return ((AccessorMixinProgressScreen) screen).get_progress_Persephone();
        if (screen instanceof LevelLoadingScreen) return (int) (((AccessorMixinLevelLoadingScreen) screen).get_loadTracker_Persephone().serverProgress() * 100.0F);
        return 0;
    }

    @Override
    public boolean canRunAsync() {
        return false;
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
