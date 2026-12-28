package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.player.HudInfo;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How full a boss bar is, in percent.
 */
public final class CurrentBossHealthPlaceholder extends WorldPlaceholder {

    private static final String INDEX = "boss_index";

    public CurrentBossHealthPlaceholder() {
        super("current_boss_health", PlaceholderCategory.WORLD, "0", INDEX, "0");
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        LerpingBossEvent bossBar = HudInfo.getBossBar(MathUtils.parseInt(dps.getValue(INDEX), -1));
        return (bossBar != null) ? String.valueOf((int) (bossBar.getProgress() * 100.0F)) : null;
    }

}
