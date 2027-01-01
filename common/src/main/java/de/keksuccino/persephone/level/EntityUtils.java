package de.keksuccino.persephone.level;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;

/**
 * Finds entities in the world. Works on the client and the server, but only in the thread of the level. The client only knows the entities that the server tells it about, which are the ones around the player.
 */
public final class EntityUtils {

    /**
     * The biggest radius for {@link #isNearby}, which is as far as the highest render distance of the game. Minecraft goes through the area in steps of 16 blocks, even if nothing is there, so without a limit, the game could freeze.
     */
    public static final double MAX_RADIUS = 512.0D;

    /** How far Minecraft looks for entities whose center is outside of the area, to the sides and below it. Bigger ones would be missing without {@link #getSearchArea}. */
    private static final double SEARCHED_BLOCKS_AT_SIDES = 2.0D;
    private static final double SEARCHED_BLOCKS_BELOW = 4.0D;

    private EntityUtils() {
    }

    /**
     * Checks if there is at least one entity of a type around another entity, for example a creeper around a player. Stops at the first one, so it's fast enough for every frame. Only really big areas with many entities take longer.
     *
     * <pre>{@code
     * if (EntityUtils.isNearby(player, EntityTypes.CREEPER, 10.0D)) playWarningSound();
     * }</pre>
     *
     * @param center Doesn't count itself.
     * @param radius How far the area goes in every direction, starting at the feet of the entity. So it's a box and not a ball. It's enough if a part of the other entity is in there. Gets limited to {@link #MAX_RADIUS}.
     * @return FALSE if the radius is negative or {@code NaN}.
     */
    public static boolean isNearby(@NotNull Entity center, @NotNull EntityType<?> type, double radius) {
        if (!(radius >= 0.0D)) return false;
        double limitedRadius = Math.min(radius, MAX_RADIUS);
        AABB area = new AABB(center.position(), center.position()).inflate(limitedRadius);
        return center.level().hasEntities(type, getSearchArea(area, type), entity -> (entity != center) && entity.getBoundingBox().intersects(area));
    }

    /**
     * Minecraft finds entities by the 16 blocks high section that their feet are in, so it can miss big ones like the ender dragon if only their border is in the area. A bigger area also finds the sections of these.
     */
    @NotNull
    private static AABB getSearchArea(@NotNull AABB area, @NotNull EntityType<?> type) {
        double sides = Math.max(0.0D, (type.getWidth() / 2.0D) - SEARCHED_BLOCKS_AT_SIDES);
        double below = Math.max(0.0D, type.getHeight() - SEARCHED_BLOCKS_BELOW);
        return ((sides > 0.0D) || (below > 0.0D)) ? new AABB(area.minX - sides, area.minY - below, area.minZ - sides, area.maxX + sides, area.maxY, area.maxZ + sides) : area;
    }

}
