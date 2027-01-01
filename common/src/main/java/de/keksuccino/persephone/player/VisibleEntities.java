package de.keksuccino.persephone.player;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds the entities that the player sees on the screen right now. Only works in the main thread of the client.
 *
 * <pre>{@code
 * for (Entity entity : VisibleEntities.find(50.0D)) this.showName(entity);
 * }</pre>
 *
 * <p>An entity is visible if all of this is true:</p>
 * <ul>
 *     <li>At least a part of it is in the picture. The zoom of spyglasses and the camera in third person count too.</li>
 *     <li>It isn't completely behind blocks. Everything that lets light through hides nothing, like glass, leaves and water, and also doors.</li>
 *     <li>It's close enough that the game shows it, which depends on its size and the video settings.</li>
 *     <li>It has something to see. So invisible players and mobs only count if the game still shows something of them, like their armor, an item in their hand, the eyes of spiders, or the outline of the glowing effect.</li>
 * </ul>
 *
 * <p>Darkness, fog and things in front of the world, like a screen, don't matter. The own player never counts, also not in third person.</p>
 *
 * <p>This always looks at the last frame that the game rendered. It's fast enough for every tick, also with hundreds of entities. Use {@link VisibleEntityTracker} to find out when something changes, and {@link LookTargets} for the thing
 * that the player looks at directly.</p>
 */
public final class VisibleEntities {

    private VisibleEntities() {
    }

    /**
     * @param maxDistance In blocks, starting at the camera.
     * @return A new list in no special order. Empty if the player is in no world.
     */
    @NotNull
    public static List<Entity> find(double maxDistance) {
        CameraView view = CameraView.getCurrent(maxDistance);
        ClientLevel level = Minecraft.getInstance().level;
        return ((view != null) && (level != null)) ? find(view, level.entitiesForRendering()) : new ArrayList<>();
    }

    @NotNull
    static List<Entity> find(@NotNull CameraView view, @NotNull Iterable<Entity> entities) {
        List<Entity> visible = new ArrayList<>();
        for (Entity entity : entities) {
            if (view.canSee(entity)) visible.add(entity);
        }
        return visible;
    }

    /**
     * Checks a single entity, which is faster than searching for it in {@link #find}.
     *
     * @param maxDistance In blocks, starting at the camera.
     * @return FALSE if the entity isn't in the world of the player anymore.
     */
    public static boolean isVisible(@NotNull Entity entity, double maxDistance) {
        if (entity.isRemoved() || (entity.level() != Minecraft.getInstance().level)) return false;
        CameraView view = CameraView.getCurrent(maxDistance);
        return (view != null) && view.canSee(entity);
    }

}
