package de.keksuccino.persephone.level;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Finds structures in the world. Only the server knows them, so all methods with a level only work there and have to run in its main thread. That includes the integrated server of singleplayer worlds.
 * See {@link PlayerStructures} for the client.
 */
public final class StructureUtils {

    private StructureUtils() {
    }

    /**
     * @return FALSE if the chunk of the position is not loaded.
     */
    public static boolean isInStructure(@NotNull ServerLevel level, @NotNull BlockPos pos, @NotNull ResourceKey<Structure> structure, @NotNull StructurePrecision precision) {
        if (!level.isLoaded(pos)) return false;
        Structure value = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(structure);
        if (value == null) return false;
        StructureManager manager = level.structureManager();
        LongSet starts = manager.getAllStructuresAt(pos).get(value);
        return (starts != null) && matches(manager, pos, value, starts, precision);
    }

    /**
     * @return All structures at the position, every type only once. Empty if the chunk of the position is not loaded.
     */
    @NotNull
    public static List<ResourceKey<Structure>> getStructuresAt(@NotNull ServerLevel level, @NotNull BlockPos pos, @NotNull StructurePrecision precision) {
        if (!level.isLoaded(pos)) return List.of();
        StructureManager manager = level.structureManager();
        Map<Structure, LongSet> references = manager.getAllStructuresAt(pos);
        if (references.isEmpty()) return List.of();
        Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        List<ResourceKey<Structure>> structures = new ArrayList<>(references.size());
        references.forEach((structure, starts) -> {
            if (matches(manager, pos, structure, starts, precision)) registry.getResourceKey(structure).ifPresent(structures::add);
        });
        return structures;
    }

    /**
     * @param starts The chunks in which structures of this type start that go through the chunk of the position.
     */
    private static boolean matches(@NotNull StructureManager manager, @NotNull BlockPos pos, @NotNull Structure structure, @NotNull LongSet starts, @NotNull StructurePrecision precision) {
        if (starts.isEmpty()) return false;
        if (precision == StructurePrecision.CHUNK) return true;
        List<StructureStart> found = new ArrayList<>(starts.size());
        manager.fillStartsForStructure(structure, starts, found::add);
        for (StructureStart start : found) {
            // The box around the whole structure is much cheaper to check than all of its parts
            if (!start.getBoundingBox().isInside(pos)) continue;
            if ((precision == StructurePrecision.BOUNDING_BOX) || manager.structureHasPieceAt(pos, start)) return true;
        }
        return false;
    }

    /**
     * @return All structures that exist, also the ones of mods and data packs. The registries of the client don't contain structures, so only use the ones of the server.
     */
    @NotNull
    public static List<ResourceKey<Structure>> getAllStructures(@NotNull RegistryAccess registries) {
        return List.copyOf(registries.lookupOrThrow(Registries.STRUCTURE).registryKeySet());
    }

    /**
     * @param id For example {@code minecraft:mansion}, or only {@code mansion}.
     * @return NULL if there is no such structure, or if the ID is invalid.
     */
    @Nullable
    public static ResourceKey<Structure> findStructure(@NotNull RegistryAccess registries, @NotNull String id) {
        ResourceKey<Structure> key = getKey(id);
        return ((key != null) && registries.lookupOrThrow(Registries.STRUCTURE).containsKey(key)) ? key : null;
    }

    /**
     * Doesn't check if the structure exists.
     *
     * @return NULL if the ID is invalid.
     */
    @Nullable
    public static ResourceKey<Structure> getKey(@NotNull String id) {
        Identifier identifier = Identifier.tryParse(id);
        return (identifier != null) ? ResourceKey.create(Registries.STRUCTURE, identifier) : null;
    }

}
