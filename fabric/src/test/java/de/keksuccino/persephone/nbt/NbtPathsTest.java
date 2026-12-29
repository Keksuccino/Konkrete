package de.keksuccino.persephone.nbt;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NbtPathsTest {

    @ParameterizedTest
    @ValueSource(strings = {"Health", "Inventory[0].id", "Inventory[{Slot:0b}]", "\"with space\".a"})
    void readsCompletePaths(String path) {
        assertTrue(NbtPaths.isValid(path));
        assertDoesNotThrow(() -> NbtPaths.parse(path));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Inventory[", "a..b", ".a", "a{b", "\"a"})
    void unfinishedPathsOnlyThrowTheExpectedException(String path) {
        assertFalse(NbtPaths.isValid(path));
        assertThrows(CommandSyntaxException.class, () -> NbtPaths.parse(path));
    }

    /**
     * Commands do the same, because the rest belongs to their next argument.
     */
    @ParameterizedTest
    @ValueSource(strings = {"Health ", "Health ???", "Health b"})
    void everythingBehindTheFirstSpaceGetsIgnored(String path) throws CommandSyntaxException {
        CompoundTag data = new CompoundTag();
        data.putInt("Health", 5);
        assertEquals(data.get("Health"), NbtPaths.parse(path).get(data).getFirst());
        assertFalse(NbtPaths.isValid(path));
    }

}
