package de.keksuccino.persephone.player;

import com.google.common.collect.Ordering;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Small helpers for things that Minecraft only calculates inside of its rendering code, or that it has no method for. Works on the client and the server.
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
     * @return What the player rides and steers if it can jump right now, like a horse with a saddle. NULL if there is nothing like that. That's when the game can show the jump bar.
     */
    @Nullable
    public static PlayerRideableJumping getJumpableMount(@NotNull Player player) {
        return ((player.getControlledVehicle() instanceof PlayerRideableJumping mount) && mount.canJump()) ? mount : null;
    }

    /**
     * If the player is in the air because of a jump or a fall. Flying, gliding, climbing, riding, swimming and sleeping don't count, although players aren't on the ground there either.
     *
     * <p>Clients don't know if other players are flying, so these count as falling then.</p>
     */
    public static boolean isJumpingOrFalling(@NotNull Player player) {
        if (player.onGround() || player.isPassenger() || player.isSleeping() || player.getAbilities().flying || player.isFallFlying()) return false;
        return !player.isInLiquid() && !player.isVisuallySwimming() && !player.onClimbable();
    }

    /**
     * If the player is sneaking, also if they only do that because there isn't enough space to stand up. Holding the sneak key while flying, gliding, swimming, sleeping or riding doesn't count.
     *
     * <p>Use this instead of {@link Player#isCrouching()}. That one means something else for the own player of the client, where it's also true while gliding with the sneak key held. The pose follows the same rules on both sides.</p>
     */
    public static boolean isSneaking(@NotNull Player player) {
        // While riding, the sneak key only is for getting off
        return player.hasPose(Pose.CROUCHING) && !player.isPassenger();
    }

    /**
     * Returns the game mode of the player. On the client, {@link Player#gameMode()} reads it from the tab list, where the own player can be missing or have an old one, because servers can change these entries.
     * This asks the game itself for the own player.
     *
     * @return NULL if the client doesn't know it, which is only possible for other players.
     */
    @Nullable
    public static GameType getGameMode(@NotNull Player player) {
        return player.isLocalPlayer() ? LocalGameMode.get(player) : player.gameMode();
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

    /**
     * Its own class, so dedicated servers never load classes of the client.
     */
    private static final class LocalGameMode {

        @Nullable
        private static GameType get(@NotNull Player player) {
            Minecraft minecraft = Minecraft.getInstance();
            // Mods can create more local players, for example to show them in a screen
            return ((minecraft.player == player) && (minecraft.gameMode != null)) ? minecraft.gameMode.getPlayerMode() : player.gameMode();
        }

    }

}
