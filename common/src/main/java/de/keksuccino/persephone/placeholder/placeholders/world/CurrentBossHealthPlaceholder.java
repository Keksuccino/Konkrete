package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.player.HudInfo;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How full a boss bar is, in percent.
 */
public final class CurrentBossHealthPlaceholder extends WorldPlaceholder {

    public CurrentBossHealthPlaceholder() {
        super("current_boss_health", Category.WORLD, "0", SharedParameters.BOSS_INDEX);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        Integer index = dps.tryGetInt(SharedParameters.BOSS_INDEX);
        LerpingBossEvent bossBar = (index != null) ? HudInfo.getBossBar(index) : null;
        return (bossBar != null) ? String.valueOf((int) (bossBar.getProgress() * 100.0F)) : null;
    }

}
