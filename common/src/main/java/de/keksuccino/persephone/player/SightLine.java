package de.keksuccino.persephone.player;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Checks if blocks hide something from a point, like the camera. Only the parts of blocks that the game treats as opaque can do that. So glass, leaves, doors, plants and fluids hide nothing, and slabs only hide what's behind their half.
 *
 * <p>Works like {@link Level#clip}, but without creating objects for every block, because this has to go through thousands of blocks per tick. Blocks in chunks that aren't loaded hide nothing.</p>
 */
final class SightLine {

    /** Stops this many blocks before the target, so a block that only touches the target doesn't count. */
    private static final double DISTANCE_TO_TARGET = 0.01D;
    /** Blocks that are farther away hide nothing. That's more than the game loads, but display entities can be millions of blocks wide, and going all the way to their corners would freeze the game. */
    private static final double MAX_DISTANCE = 1024.0D;

    private final Sections sections;
    private final Vec3 from;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** Where {@link #section} is. Nearly every block is in the same section as the one before it, and finding the section takes much longer than reading a block. */
    private int sectionX;
    private int sectionY;
    private int sectionZ;
    @Nullable
    private LevelChunkSection section;
    /** The last full block that was in the way. Most of the time, it also hides the next point, because that's close to the last one. Checking that is much faster than going through all blocks again. */
    private int blockingX;
    private int blockingY;
    private int blockingZ;
    private boolean hasBlocking = false;

    SightLine(@NotNull Sections sections, @NotNull Vec3 from) {
        this.sections = sections;
        this.from = from;
        this.setSection(SectionPos.blockToSectionCoord(from.x), SectionPos.blockToSectionCoord(from.y), SectionPos.blockToSectionCoord(from.z));
    }

    /**
     * @return FALSE if there is a block between the start and the target. Also if the start is inside of an opaque block.
     */
    boolean isFree(double toX, double toY, double toZ) {
        double deltaX = toX - this.from.x;
        double deltaY = toY - this.from.y;
        double deltaZ = toZ - this.from.z;
        double distance = Math.sqrt(Mth.lengthSquared(deltaX, deltaY, deltaZ));
        double end = Math.min(1.0D - (DISTANCE_TO_TARGET / distance), MAX_DISTANCE / distance);
        // Too close to have something in between, or no real position
        if (!((end > 0.0D) && (end < 1.0D))) return true;
        int x = Mth.floor(this.from.x);
        int y = Mth.floor(this.from.y);
        int z = Mth.floor(this.from.z);
        int stepX = Mth.sign(deltaX);
        int stepY = Mth.sign(deltaY);
        int stepZ = Mth.sign(deltaZ);
        // Everything is a part of the whole way here: how long it takes to get through one block, and when the line reaches the next one
        double blockX = (stepX != 0) ? (stepX / deltaX) : Double.MAX_VALUE;
        double blockY = (stepY != 0) ? (stepY / deltaY) : Double.MAX_VALUE;
        double blockZ = (stepZ != 0) ? (stepZ / deltaZ) : Double.MAX_VALUE;
        if (this.hasBlocking && this.isBehindBlocking(deltaX, deltaY, deltaZ, end)) return false;
        double nextX = (stepX != 0) ? (blockX * ((stepX > 0) ? (x + 1 - this.from.x) : (this.from.x - x))) : Double.MAX_VALUE;
        double nextY = (stepY != 0) ? (blockY * ((stepY > 0) ? (y + 1 - this.from.y) : (this.from.y - y))) : Double.MAX_VALUE;
        double nextZ = (stepZ != 0) ? (blockZ * ((stepZ > 0) ? (z + 1 - this.from.z) : (this.from.z - z))) : Double.MAX_VALUE;
        while (true) {
            if (this.isBlocked(x, y, z, deltaX, deltaY, deltaZ, end)) return false;
            if ((nextX < nextY) && (nextX < nextZ)) {
                if (nextX > end) return true;
                x += stepX;
                nextX += blockX;
            } else if (nextY < nextZ) {
                if (nextY > end) return true;
                y += stepY;
                nextY += blockY;
            } else {
                if (nextZ > end) return true;
                z += stepZ;
                nextZ += blockZ;
            }
        }
    }

    private boolean isBlocked(int x, int y, int z, double deltaX, double deltaY, double deltaZ, double end) {
        int currentX = SectionPos.blockToSectionCoord(x);
        int currentY = SectionPos.blockToSectionCoord(y);
        int currentZ = SectionPos.blockToSectionCoord(z);
        if ((currentX != this.sectionX) || (currentY != this.sectionY) || (currentZ != this.sectionZ)) this.setSection(currentX, currentY, currentZ);
        if (this.section == null) return false;
        BlockState state = this.section.getBlockState(SectionPos.sectionRelative(x), SectionPos.sectionRelative(y), SectionPos.sectionRelative(z));
        if (!state.canOcclude()) return false;
        if (state.isSolidRender()) {
            this.blockingX = x;
            this.blockingY = y;
            this.blockingZ = z;
            this.hasBlocking = true;
            return true;
        }
        // Only the few blocks that aren't full, like slabs, need the exact way
        return state.getOcclusionShape().clip(this.from, this.from.add(deltaX * end, deltaY * end, deltaZ * end), this.pos.set(x, y, z)) != null;
    }

    /**
     * If the way goes through the last blocking block. That's the case if there is a part of the way where it's between the two sides of the block in all three directions at once.
     */
    private boolean isBehindBlocking(double deltaX, double deltaY, double deltaZ, double end) {
        double x = this.blockingX - this.from.x;
        double y = this.blockingY - this.from.y;
        double z = this.blockingZ - this.from.z;
        // Without a movement in a direction, these become infinite or NaN. NaN only happens exactly on the side of a block, and fails the check below, which only means that it takes the long way.
        double firstX = x / deltaX;
        double firstY = y / deltaY;
        double firstZ = z / deltaZ;
        double secondX = (x + 1.0D) / deltaX;
        double secondY = (y + 1.0D) / deltaY;
        double secondZ = (z + 1.0D) / deltaZ;
        double enter = Math.max(Math.max(Math.min(firstX, secondX), Math.min(firstY, secondY)), Math.min(firstZ, secondZ));
        double leave = Math.min(Math.min(Math.max(firstX, secondX), Math.max(firstY, secondY)), Math.max(firstZ, secondZ));
        return (enter < leave) && (leave > 0.0D) && (enter < end);
    }

    private void setSection(int x, int y, int z) {
        this.sectionX = x;
        this.sectionY = y;
        this.sectionZ = z;
        LevelChunkSection current = this.sections.get(x, y, z);
        this.section = ((current != null) && !current.hasOnlyAir()) ? current : null;
    }

    /**
     * Where the blocks come from.
     */
    @FunctionalInterface
    interface Sections {

        /**
         * @return NULL if there are no blocks, because the chunk isn't loaded, or because it's above or below the world.
         */
        @Nullable
        LevelChunkSection get(int x, int y, int z);

        /**
         * Only works in the thread of the level.
         */
        @NotNull
        static Sections of(@NotNull Level level) {
            return (x, y, z) -> {
                if ((y < level.getMinSectionY()) || (y > level.getMaxSectionY())) return null;
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                return (chunk != null) ? chunk.getSection(level.getSectionIndexFromSectionY(y)) : null;
            };
        }

    }

}
