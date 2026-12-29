package de.keksuccino.persephone.nbt;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.NbtPathArgument;
import org.jetbrains.annotations.NotNull;

/**
 * Parses the text of NBT paths, like {@code Inventory[0].id}. They say where something is in NBT data, and are the same ones that commands like {@code /data get} use.
 */
public final class NbtPaths {

    private NbtPaths() {
    }

    /**
     * Turns the text of a path into Minecraft's class for paths. Its {@link NbtPathArgument.NbtPath#get(net.minecraft.nbt.Tag) get(tag)} returns everything that the path finds in the tag, and throws
     * an exception if there is nothing.
     *
     * <p>Like in commands, the path ends at the first space that isn't inside of quotes or curly brackets, so everything behind it gets ignored. {@link #isValid(String)} doesn't accept such text, so
     * use it first for text from users.</p>
     *
     * <p>Empty text is a valid path too. It leads to the whole tag.</p>
     *
     * @throws CommandSyntaxException If the text isn't a valid path, also if it's not complete yet, like {@code Inventory[}.
     */
    @NotNull
    public static NbtPathArgument.NbtPath parse(@NotNull String path) throws CommandSyntaxException {
        return parse(new StringReader(path));
    }

    /**
     * If the text is a path and has nothing else behind it. Also true for empty text, which is the path to the whole tag.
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
