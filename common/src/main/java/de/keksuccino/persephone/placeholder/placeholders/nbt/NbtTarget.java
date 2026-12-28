package de.keksuccino.persephone.placeholder.placeholders.nbt;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;

/**
 * Something on the server that has NBT data.
 */
public sealed interface NbtTarget {

    record OfEntity(@NotNull Entity entity) implements NbtTarget {
    }

    record OfBlock(@NotNull BlockEntity block) implements NbtTarget {
    }

    /**
     * A command storage, which doesn't have to exist.
     */
    record OfStorage(@NotNull Identifier id) implements NbtTarget {
    }

}
