package de.keksuccino.persephone.player;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds what an entity looks at. Unlike {@code Minecraft.getInstance().hitResult}, this also works beyond the reach of the player, and on the server.
 */
public final class LookTargets {

    private LookTargets() {
    }

    /**
     * Finds the closest block or entity in the view direction. Works like the crosshair of the game: it goes through fluids, and only stops at entities that players can hit.
     *
     * @param maxDistance In blocks, starting at the eyes.
     * @param partialTick How far the current frame is between the last tick and this one, or 1 outside of rendering.
     * @return A {@link net.minecraft.world.phys.EntityHitResult} or {@link BlockHitResult}, or NULL if there is nothing.
     */
    @Nullable
    public static HitResult find(@NotNull Entity viewer, double maxDistance, float partialTick) {
        Vec3 eyes = viewer.getEyePosition(partialTick);
        HitResult block = viewer.pick(maxDistance, partialTick, false);
        boolean hitsBlock = block.getType() == HitResult.Type.BLOCK;
        double maxDistanceSqr = hitsBlock ? block.getLocation().distanceToSqr(eyes) : Mth.square(maxDistance);
        // Entities behind the block can't be seen, so this only searches up to the block
        Vec3 view = viewer.getViewVector(partialTick).scale(Math.sqrt(maxDistanceSqr));
        AABB searchBox = viewer.getBoundingBox().expandTowards(view).inflate(1.0D);
        HitResult entity = ProjectileUtil.getEntityHitResult(viewer, eyes, eyes.add(view), searchBox, EntitySelector.CAN_BE_PICKED, maxDistanceSqr);
        if (entity != null) return entity;
        return hitsBlock ? block : null;
    }

}
