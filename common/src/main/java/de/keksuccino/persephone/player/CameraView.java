package de.keksuccino.persephone.player;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.monster.creaking.Creaking;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * What the camera of the game shows at a single moment. Finds out if entities are in the picture, without using anything of the rendering of entities, so it doesn't matter which mods change that.
 */
final class CameraView {

    /**
     * The points of an entity that can be visible, as parts of its width, height and depth. The most likely ones come first, because the search ends at the first visible one. After that, every point is close to the one before it, which
     * makes {@link SightLine} faster. The corners are needed for entities that only look around a corner, and are a bit inside, because nearly no entity fills its whole box.
     */
    private static final double[] POINTS = {
            0.5D, 0.5D, 0.5D,
            0.5D, 0.9D, 0.5D, 0.1D, 0.9D, 0.1D, 0.9D, 0.9D, 0.1D, 0.9D, 0.9D, 0.9D, 0.1D, 0.9D, 0.9D,
            0.5D, 0.1D, 0.5D, 0.1D, 0.1D, 0.1D, 0.9D, 0.1D, 0.1D, 0.9D, 0.1D, 0.9D, 0.1D, 0.1D, 0.9D
    };

    private final Player player;
    private final Entity viewer;
    private final Vec3 position;
    private final Frustum frustum;
    private final SightLine sightLine;
    private final double maxDistanceSqr;

    /**
     * @param viewer Whose eyes the camera uses. Mostly the player, but spectators can also look through the eyes of other entities.
     * @param frustum Already has to know the position.
     */
    CameraView(@NotNull Player player, @NotNull Entity viewer, @NotNull Vec3 position, @NotNull Frustum frustum, @NotNull SightLine.Sections sections, double maxDistance) {
        this.player = player;
        this.viewer = viewer;
        this.position = position;
        this.frustum = frustum;
        this.sightLine = new SightLine(sections, position);
        this.maxDistanceSqr = (maxDistance >= 0.0D) ? (maxDistance * maxDistance) : -1.0D;
    }

    /**
     * @return The view of the last frame, or NULL if the player is in no world, or if the game didn't render it yet.
     */
    @Nullable
    static CameraView getCurrent(double maxDistance) {
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.mainCamera();
        Entity viewer = camera.entity();
        if ((minecraft.level == null) || (minecraft.player == null) || (viewer == null) || !camera.isInitialized()) return null;
        // Not the frustum of the camera, because that one never gets smaller than the normal field of view, so it doesn't fit to spyglasses and other ways to zoom. Shader packs can also turn it off.
        Frustum frustum = new Frustum(camera.getViewRotationProjectionMatrix(new Matrix4f()), new Matrix4f());
        Vec3 position = camera.position();
        frustum.prepare(position.x, position.y, position.z);
        return new CameraView(minecraft.player, viewer, position, frustum, SightLine.Sections.of(minecraft.level), maxDistance);
    }

    /**
     * @return The eyes of the viewer. Not the position of the camera, because that's behind or in front of the player in third person.
     */
    @NotNull
    Vec3 getEyes() {
        return this.viewer.getEyePosition();
    }

    boolean canSee(@NotNull Entity entity) {
        if ((entity == this.viewer) || (entity == this.player)) return false;
        // Not getBoundingBox, because display entities are only a point there, and have the size they get shown in here
        AABB box = entity.getInterpolatedBoundingBox(1.0F);
        // Sorted by how long it takes
        if (!(box.distanceToSqr(this.position) <= this.maxDistanceSqr) || !entity.shouldRender(this.position.x, this.position.y, this.position.z)) return false;
        return this.frustum.isVisible(box) && this.isShown(entity) && this.isInFrontOfBlocks(box);
    }

    /**
     * If there is something to see of the entity, which invisible ones can still have. Only mobs, players and item frames care about being invisible, the game always shows everything else.
     */
    private boolean isShown(@NotNull Entity entity) {
        if (entity instanceof Interaction) return false;
        if (!(entity instanceof LivingEntity) && !(entity instanceof ItemFrame)) return true;
        if (!entity.isInvisibleTo(this.player) || entity.isCurrentlyGlowing()) return true;
        if (entity instanceof ItemFrame frame) return !frame.getItem().isEmpty();
        // The game always shows their eyes, but the ones of creakings only glow while they are active
        if ((entity instanceof Spider) || (entity instanceof Enderman) || (entity instanceof Phantom) || (entity instanceof Breeze)) return true;
        if ((entity instanceof Creaking creaking) && creaking.isActive()) return true;
        // A lot of servers use these as floating texts
        if ((entity instanceof ArmorStand) && entity.isCustomNameVisible()) return true;
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            if (!((LivingEntity)entity).getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }

    /**
     * If at least one point of the box isn't behind blocks.
     */
    private boolean isInFrontOfBlocks(@NotNull AABB box) {
        double sizeX = box.getXsize();
        double sizeY = box.getYsize();
        double sizeZ = box.getZsize();
        for (int i = 0; i < POINTS.length; i += 3) {
            if (this.sightLine.isFree(box.minX + (sizeX * POINTS[i]), box.minY + (sizeY * POINTS[i + 1]), box.minZ + (sizeZ * POINTS[i + 2]))) return true;
        }
        return false;
    }

}
