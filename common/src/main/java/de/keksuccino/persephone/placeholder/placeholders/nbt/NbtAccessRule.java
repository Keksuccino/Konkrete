package de.keksuccino.persephone.placeholder.placeholders.nbt;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;

/**
 * Lets players without the permission for {@code /data get} read some NBT data of the server, see {@link ServerNbtReader#addAccessRule(NbtAccessRule)}.
 */
@FunctionalInterface
public interface NbtAccessRule {

    /**
     * Gets called for every request in the main thread of the server, so this has to be fast.
     *
     * @return TRUE lets the player read all data of the target. FALSE leaves the decision to the other rules.
     */
    boolean isAllowed(@NotNull ServerPlayer player, @NotNull NbtTarget target);

}
