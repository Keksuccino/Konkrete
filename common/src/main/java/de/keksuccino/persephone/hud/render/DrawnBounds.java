package de.keksuccino.persephone.hud.render;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.ScreenArea;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import java.util.HashSet;
import java.util.Set;

/**
 * Finds out where something really is in the GUI. Vanilla only needs to know this to sort things into layers, so what mods tell there can be completely wrong, and everything still looks right.
 */
@ApiStatus.Internal
public final class DrawnBounds {

    /** Arms, armor and items are outside of the box that an entity has in the world. */
    private static final float ENTITY_WIDTH_FACTOR = 1.8F;
    private static final float ENTITY_HEIGHT_FACTOR = 1.05F;

    /** One big part of this many on the screen is worth a closer look, because most things in the HUD are smaller. */
    private static final int BIG_AREA = 8;
    /** Wrong bounds still have something to do with the real ones most of the time, for example the same center. */
    private static final int MAX_DISTANCE = 16;

    /** Classes of mods that only work with the buffer of vanilla. */
    private static final Set<Class<?>> UNMEASURABLE = new HashSet<>();

    private DrawnBounds() {
    }

    /**
     * @param alwaysVisible TRUE if vanilla draws it no matter which bounds it has. Otherwise, things without bounds are invisible.
     * @return NULL if it's invisible.
     */
    @Nullable
    public static ScreenRectangle of(@NotNull ScreenArea content, boolean alwaysVisible, int screenWidth, int screenHeight) {
        ScreenRectangle bounds = content.bounds();
        if (content instanceof GuiEntityRenderState entity) return (bounds != null) ? getEntityBounds(entity, bounds) : null;
        if (!(content instanceof GuiElementRenderState element)) return bounds;
        if (bounds == null) return alwaysVisible ? measure(element) : null;
        if (isVanilla(element) || isPlausible(bounds, screenWidth, screenHeight)) return bounds;
        ScreenRectangle measured = measure(element);
        // Some mods calculate the position in their shader, so the vertices can be anywhere
        return ((measured != null) && isNear(measured, bounds)) ? measured : bounds;
    }

    private static boolean isNear(@NotNull ScreenRectangle first, @NotNull ScreenRectangle second) {
        return ((first.left() - second.right()) <= MAX_DISTANCE) && ((second.left() - first.right()) <= MAX_DISTANCE) && ((first.top() - second.bottom()) <= MAX_DISTANCE) && ((second.top() - first.bottom()) <= MAX_DISTANCE);
    }

    /**
     * True if the bounds say nothing about what the player sees, for example if a mod draws a map into a transparent picture that is as big as the screen.
     */
    public static boolean isVague(@NotNull ScreenArea content, int screenWidth, int screenHeight) {
        ScreenRectangle bounds = content.bounds();
        if (bounds == null) return true;
        return (content instanceof PictureInPictureRenderState) && !(content instanceof GuiEntityRenderState) && (bounds.width() >= screenWidth) && (bounds.height() >= screenHeight);
    }

    private static boolean isVanilla(@NotNull GuiElementRenderState element) {
        return element.getClass().getName().startsWith("net.minecraft.");
    }

    private static boolean isPlausible(@NotNull ScreenRectangle area, int screenWidth, int screenHeight) {
        boolean big = ((area.width() * area.height()) * BIG_AREA) > (screenWidth * screenHeight);
        return !big && (area.left() >= 0) && (area.top() >= 0) && (area.right() <= screenWidth) && (area.bottom() <= screenHeight);
    }

    @Nullable
    private static ScreenRectangle measure(@NotNull GuiElementRenderState element) {
        if (UNMEASURABLE.contains(element.getClass())) return null;
        MeasuringVertexConsumer consumer = new MeasuringVertexConsumer();
        try {
            element.buildVertices(consumer);
        } catch (RuntimeException ex) {
            UNMEASURABLE.add(element.getClass());
            return null;
        }
        ScreenRectangle area = consumer.getArea();
        ScreenRectangle scissor = element.scissorArea();
        return ((area != null) && (scissor != null)) ? scissor.intersection(area) : area;
    }

    /**
     * Mods often use a much bigger picture for an entity than they need, sometimes even one for the whole screen. So this calculates where the entity is in the picture, like vanilla does when it draws it.
     */
    @Nullable
    private static ScreenRectangle getEntityBounds(@NotNull GuiEntityRenderState state, @NotNull ScreenRectangle bounds) {
        EntityRenderState entity = state.renderState();
        float width = entity.boundingBoxWidth * ENTITY_WIDTH_FACTOR;
        float height = entity.boundingBoxHeight * ENTITY_HEIGHT_FACTOR;
        if ((width <= 0.0F) || (height <= 0.0F)) return bounds;
        float left = Float.POSITIVE_INFINITY;
        float top = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY;
        float bottom = Float.NEGATIVE_INFINITY;
        Vector3f corner = new Vector3f();
        for (int i = 0; i < 8; i++) {
            corner.set(((i & 1) == 0) ? -width * 0.5F : width * 0.5F, ((i & 2) == 0) ? 0.0F : height, ((i & 4) == 0) ? -width * 0.5F : width * 0.5F);
            state.rotation().transform(corner).add(state.translation()).mul(state.scale());
            left = Math.min(left, corner.x());
            top = Math.min(top, corner.y());
            right = Math.max(right, corner.x());
            bottom = Math.max(bottom, corner.y());
        }
        int x = Mth.floor(left + ((state.x0() + state.x1()) * 0.5F));
        int y = Mth.floor(top + ((state.y0() + state.y1()) * 0.5F));
        ScreenRectangle area = new ScreenRectangle(x, y, Mth.ceil(right - left), Mth.ceil(bottom - top));
        ScreenRectangle visible = bounds.intersection(area);
        return (visible != null) ? visible : bounds;
    }

}
