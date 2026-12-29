package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.parameter.Parameter;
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
 * The name of a boss bar, as text with formatting codes or as JSON component.
 */
public final class BossNamePlaceholder extends WorldPlaceholder {

    private static final Parameter INDEX = SharedParameters.BOSS_INDEX.toBuilder().optional().build();

    public BossNamePlaceholder() {
        super("boss_name", Category.WORLD, "", INDEX, SharedParameters.AS_JSON);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        LerpingBossEvent bossBar = HudInfo.getBossBar(dps.getInt(INDEX));
        return (bossBar != null) ? CurrentTitlePlaceholder.toText(bossBar.getName(), dps.getBoolean(SharedParameters.AS_JSON), level.registryAccess()) : null;
    }

}
