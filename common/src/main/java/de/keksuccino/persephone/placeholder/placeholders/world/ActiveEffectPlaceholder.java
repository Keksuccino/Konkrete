package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.player.PlayerUtils;
import de.keksuccino.persephone.registry.Category;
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

    private static final Parameter INDEX = Parameter.builder("effect_index", ParameterType.INTEGER).min(0).defaultValue("0").optional().build();

    public ActiveEffectPlaceholder() {
        super("active_effect", Category.PLAYER, "", INDEX);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        int index = dps.getInt(INDEX);
        if ((index < 0) || (index >= player.getActiveEffects().size())) return null;
        MobEffectInstance effect = PlayerUtils.getEffects(player).get(index);
        Identifier key = BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value());
        return (key != null) ? key.toString() : null;
    }

}
