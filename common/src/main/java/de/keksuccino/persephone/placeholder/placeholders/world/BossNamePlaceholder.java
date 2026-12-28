package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.player.HudInfo;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The name of a boss bar, as text with formatting codes or as JSON component.
 */
public final class BossNamePlaceholder extends WorldPlaceholder {

    public BossNamePlaceholder() {
        super("boss_name", PlaceholderCategory.WORLD, "", "boss_index", "0", "as_json", "false");
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        LerpingBossEvent bossBar = HudInfo.getBossBar(dps.getInt("boss_index", 0));
        return (bossBar != null) ? CurrentTitlePlaceholder.toText(bossBar.getName(), dps.getBoolean("as_json", false), level.registryAccess()) : null;
    }

}
