package de.keksuccino.persephone.player;

import com.google.common.collect.Ordering;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Small helpers for things that Minecraft only calculates inside of its rendering code. Works on the client and the server.
 */
public final class PlayerUtils {

    private PlayerUtils() {
    }

    /**
     * @return The animal the player rides and steers. NULL if there is none, or if it has no health, like boats and minecarts.
     */
    @Nullable
    public static LivingEntity getMount(@NotNull Player player) {
        return (player.getControlledVehicle() instanceof LivingEntity mount) ? mount : null;
    }

    /**
     * @return The active effects in the order the HUD shows them.
     */
    @NotNull
    public static List<MobEffectInstance> getEffects(@NotNull LivingEntity entity) {
        return Ordering.<MobEffectInstance>natural().reverse().sortedCopy(entity.getActiveEffects());
    }

    /**
     * @return How far the entity is with eating, drinking, drawing a bow and so on, from 0 to 1. 0 if it doesn't use an item. For bows, this is the power of the shot, so it reaches 1 long before
     *         the item can't get used longer.
     */
    public static float getItemUseProgress(@NotNull LivingEntity entity) {
        if (!entity.isUsingItem()) return 0.0F;
        ItemStack item = entity.getUseItem();
        if (item.getItem() instanceof BowItem) return BowItem.getPowerForTime(entity.getTicksUsingItem());
        int duration = item.getUseDuration(entity);
        return (duration > 0) ? Math.clamp(entity.getTicksUsingItem() / (float) duration, 0.0F, 1.0F) : 0.0F;
    }

}
