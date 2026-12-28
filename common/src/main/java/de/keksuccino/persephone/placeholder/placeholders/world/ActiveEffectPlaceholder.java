package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.player.PlayerUtils;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The key of an active effect, in the order the HUD shows them.
 */
public final class ActiveEffectPlaceholder extends WorldPlaceholder {

    private static final String INDEX = "effect_index";

    public ActiveEffectPlaceholder() {
        super("active_effect", PlaceholderCategory.WORLD, "", INDEX, "0");
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        int index = dps.getInt(INDEX, 0);
        if ((index < 0) || (index >= player.getActiveEffects().size())) return null;
        MobEffectInstance effect = PlayerUtils.getEffects(player).get(index);
        Identifier key = BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value());
        return (key != null) ? key.toString() : null;
    }

}
