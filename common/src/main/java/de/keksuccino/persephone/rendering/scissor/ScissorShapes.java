package de.keksuccino.persephone.rendering.scissor;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.renderpearl.api.GpuFormat;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinBufferBuilder;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinByteBufferBuilder;
import de.keksuccino.persephone.rendering.GuiElements;
import de.keksuccino.persephone.rendering.GuiRenderAction;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fc;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Makes {@link GuiGraphicsExtractor#enableScissor(int, int, int, int)} and scrolling labels work in rotated poses. This happens automatically, so nothing has to get enabled.
 *
 * <p>The GPU can only cut to rectangles that aren't rotated. So the scissor becomes the smallest rectangle around the rotated one and remembers the {@link ScissorShape} it stands for.
 * Elements keep the rectangle of the scissor they are in, which brings the shape to the GUI renderer, where the vertices of the elements get cut to it.</p>
 *
 * <p>{@link GuiRenderAction}s draw on their own, so they have to cut to the rectangle and the shape themselves.</p>
 */
public final class ScissorShapes {

    /** Smaller entries come from rounding, for example after a rotation by 180 degrees. */
    private static final float ROTATION_TOLERANCE = 1.0E-6F;
    /** Edges this close to a whole unit count as exactly on it, so rounding doesn't make a scissor one unit bigger. */
    private static final float EDGE_TOLERANCE = 1.0E-3F;
    private static final String POSITION_ELEMENT = "Position";
    // Only the render thread builds the meshes of the GUI, so one clipper is enough
    private static final ScissorShapeClipper CLIPPER = new ScissorShapeClipper();
    /** Contains NULL for formats with components that can't get interpolated. */
    private static final Map<VertexFormat, ScissorShapeClipper.VertexLayout> LAYOUTS = new IdentityHashMap<>();

    private ScissorShapes() {
    }

    /**
     * The shape of a scissor, or NULL if the scissor shows its whole rectangle. The shape can be bigger than the rectangle, for example if there is a normal scissor inside of a rotated one,
     * so only what is in the rectangle and in the shape is visible. Get the active scissor with {@link GuiElements#getScissor(GuiGraphicsExtractor)}.
     */
    @Nullable
    public static ScissorShape getShape(@Nullable ScreenRectangle rectangle) {
        return (rectangle != null) ? ((ScissorShapeHolder)(Object)rectangle).getScissorShape_Persephone() : null;
    }

    /**
     * Makes a scissor only show the part of its rectangle that is in the shape. Never use this for {@link ScreenRectangle#empty()}, because it's shared.
     */
    public static void setShape(@NotNull ScreenRectangle rectangle, @Nullable ScissorShape shape) {
        ((ScissorShapeHolder)(Object)rectangle).setScissorShape_Persephone(shape);
    }

    /**
     * Returns a scissor that only shows what both scissors show, including their shapes.
     *
     * @param outer NULL if everything is visible
     */
    @NotNull
    public static ScreenRectangle intersect(@Nullable ScreenRectangle outer, @NotNull ScreenRectangle inner) {
        if (outer == null) return inner;
        ScreenRectangle intersection = outer.intersection(inner);
        if (intersection == null) return ScreenRectangle.empty();
        ScissorShape shape = ScissorShape.intersect(getShape(outer), getShape(inner));
        if (shape != null) setShape(intersection, shape);
        return intersection;
    }

    /**
     * Returns the scissor for a rectangle in a rotated or mirrored pose, or NULL if the pose only moves and scales, which vanilla already handles correctly.
     */
    @ApiStatus.Internal
    @Nullable
    public static ScreenRectangle transform(@NotNull Matrix3x2fc pose, int left, int top, int right, int bottom) {
        return (!isRotated(pose) && (pose.m00() >= 0.0F) && (pose.m11() >= 0.0F)) ? null : transformExact(pose, left, top, right, bottom);
    }

    /**
     * Applies a pose to a finished scissor, which can already have a shape. Always a new object, so it can get a shape.
     */
    @ApiStatus.Internal
    @NotNull
    public static ScreenRectangle transform(@NotNull Matrix3x2fc pose, @NotNull ScreenRectangle scissor) {
        ScissorShape shape = getShape(scissor);
        ScreenRectangle transformed = transformExact(pose, scissor.left(), scissor.top(), scissor.right(), scissor.bottom());
        if (shape != null) setShape(transformed, ScissorShape.intersect(getShape(transformed), shape.transform(pose)));
        return transformed;
    }

    /**
     * Returns the scissor for a rectangle in any pose. Always a new object, so it can get a shape.
     */
    @ApiStatus.Internal
    @NotNull
    public static ScreenRectangle transformExact(@NotNull Matrix3x2fc pose, int left, int top, int right, int bottom) {
        ScissorShape shape = ScissorShape.ofRectangle(pose, left, top, right, bottom);
        ScreenRectangle bounds = getBounds(shape);
        if (isRotated(pose)) setShape(bounds, shape);
        return bounds;
    }

    private static boolean isRotated(@NotNull Matrix3x2fc pose) {
        return (Math.abs(pose.m01()) > ROTATION_TOLERANCE) || (Math.abs(pose.m10()) > ROTATION_TOLERANCE);
    }

    /**
     * The smallest rectangle around the shape. Always a new object, so it can get a shape.
     */
    @NotNull
    static ScreenRectangle getBounds(@NotNull ScissorShape shape) {
        if (shape.isEmpty()) return new ScreenRectangle(0, 0, 0, 0);
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < shape.getCornerCount(); i++) {
            minX = Math.min(minX, shape.getCornerX(i));
            minY = Math.min(minY, shape.getCornerY(i));
            maxX = Math.max(maxX, shape.getCornerX(i));
            maxY = Math.max(maxY, shape.getCornerY(i));
        }
        int left = Mth.floor(minX + EDGE_TOLERANCE);
        int top = Mth.floor(minY + EDGE_TOLERANCE);
        return new ScreenRectangle(left, top, Mth.ceil(maxX - EDGE_TOLERANCE) - left, Mth.ceil(maxY - EDGE_TOLERANCE) - top);
    }

    /**
     * Cuts the vertices that the builder got after it had the given number of vertices.
     *
     * <p>They are the last ones in the builder, so they get replaced in place: the builder forgets them and gets the cut ones instead.
     * Only quads and triangles can get cut. Everything else stays visible in the whole rectangle around the shape.</p>
     */
    @ApiStatus.Internal
    public static void clipAddedVertices(@NotNull BufferBuilder builder, int firstVertex, @NotNull ScissorShape shape) {
        AccessorMixinBufferBuilder access = (AccessorMixinBufferBuilder)builder;
        int vertexCount = access.get_vertices_Persephone() - firstVertex;
        if (vertexCount <= 0) return;
        int verticesPerPrimitive = switch (access.get_primitiveTopology_Persephone()) {
            case QUADS -> 4;
            case TRIANGLES -> 3;
            default -> 0;
        };
        if (verticesPerPrimitive == 0) return;
        ScissorShapeClipper.VertexLayout layout = getLayout(access.get_format_Persephone());
        if (layout == null) return;

        int vertexSize = access.get_vertexSize_Persephone();
        ByteBufferBuilder byteBuffer = access.get_buffer_Persephone();
        AccessorMixinByteBufferBuilder byteBufferAccess = (AccessorMixinByteBufferBuilder)byteBuffer;
        long addedBytes = (long)vertexCount * vertexSize;
        long addedOffset = byteBufferAccess.get_writeOffset_Persephone() - addedBytes;
        ByteBuffer added = MemoryUtil.memByteBuffer(byteBufferAccess.get_pointer_Persephone() + addedOffset, (int)addedBytes);
        int written = CLIPPER.clip(added, vertexCount, layout, verticesPerPrimitive, shape);
        if (written == ScissorShapeClipper.UNCHANGED) return;

        // Moving the write offset back frees the bytes of the added vertices, so the cut ones take their place
        byteBufferAccess.set_writeOffset_Persephone(addedOffset);
        if (written > 0) {
            long target = byteBuffer.reserve(written * vertexSize);
            MemoryUtil.memCopy(MemoryUtil.memAddress(CLIPPER.getOutput()), target, (long)written * vertexSize);
        }
        int vertices = firstVertex + written;
        access.set_vertices_Persephone(vertices);
        // The builder remembers its last vertex and what is still missing in it. The cut vertices are complete.
        long lastVertex = byteBufferAccess.get_pointer_Persephone() + byteBufferAccess.get_writeOffset_Persephone() - vertexSize;
        access.set_vertexPointer_Persephone((vertices > 0) ? lastVertex : -1L);
        access.set_elementsToFill_Persephone(0);
    }

    @Nullable
    private static ScissorShapeClipper.VertexLayout getLayout(@NotNull VertexFormat format) {
        if (LAYOUTS.containsKey(format)) return LAYOUTS.get(format);
        ScissorShapeClipper.VertexLayout layout = createLayout(format);
        LAYOUTS.put(format, layout);
        return layout;
    }

    @Nullable
    private static ScissorShapeClipper.VertexLayout createLayout(@NotNull VertexFormat format) {
        ScissorShapeClipper.VertexLayout.Builder builder = ScissorShapeClipper.VertexLayout.builder(format.getVertexSize());
        boolean hasPosition = false;
        for (VertexFormatElement element : format.getElements()) {
            GpuFormat elementFormat = element.format();
            if (POSITION_ELEMENT.equals(element.name())) {
                if (elementFormat != GpuFormat.RGB32_FLOAT) return null;
                builder.position(element.offset());
                hasPosition = true;
                continue;
            }
            ScissorShapeClipper.ComponentType type = switch (elementFormat.componentType()) {
                case UNORM_8, UINT_8 -> ScissorShapeClipper.ComponentType.UBYTE;
                case SNORM_8, SINT_8 -> ScissorShapeClipper.ComponentType.BYTE;
                case UNORM_16, UINT_16 -> ScissorShapeClipper.ComponentType.USHORT;
                case SNORM_16, SINT_16 -> ScissorShapeClipper.ComponentType.SHORT;
                case UINT_32 -> ScissorShapeClipper.ComponentType.UINT;
                case SINT_32 -> ScissorShapeClipper.ComponentType.INT;
                case FLOAT_32 -> ScissorShapeClipper.ComponentType.FLOAT;
                // Half floats and packed formats can't get interpolated component by component
                default -> null;
            };
            if (type == null) return null;
            builder.add(element.offset(), type, elementFormat.componentCount());
        }
        return hasPosition ? builder.build() : null;
    }

}
