package de.keksuccino.persephone.nbt;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.NbtPathArgument;
import org.jetbrains.annotations.NotNull;

/**
 * Reads paths into NBT data, like the ones of {@code /data get}, for example {@code Inventory[0].id}.
 */
public final class NbtPaths {

    private NbtPaths() {
    }

    /**
     * Like in commands, the path ends at the first space, so everything behind it gets ignored.
     */
    @NotNull
    public static NbtPathArgument.NbtPath parse(@NotNull String path) throws CommandSyntaxException {
        return parse(new StringReader(path));
    }

    /**
     * If the text is a path and has nothing else behind it.
     */
    public static boolean isValid(@NotNull String path) {
        try {
            StringReader reader = new StringReader(path);
            parse(reader);
            return !reader.canRead();
        } catch (CommandSyntaxException ex) {
            return false;
        }
    }

    @NotNull
    private static NbtPathArgument.NbtPath parse(@NotNull StringReader reader) throws CommandSyntaxException {
        try {
            return NbtPathArgument.nbtPath().parse(reader);
        } catch (StringIndexOutOfBoundsException ex) {
            // Minecraft reads behind the end of unfinished paths like "Inventory[", which happens all the time while someone types
            throw NbtPathArgument.ERROR_INVALID_NODE.createWithContext(reader);
        }
    }

}
