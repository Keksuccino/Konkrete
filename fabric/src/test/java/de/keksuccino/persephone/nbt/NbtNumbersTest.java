package de.keksuccino.persephone.nbt;

import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NbtNumbersTest {

    @ParameterizedTest
    @MethodSource("scaledNumbers")
    void scaledNumbersKeepTheirTypeIfTheyFit(NumericTag number, double scale, String expected) {
        assertEquals(expected, NbtNumbers.format(number, scale));
    }

    private static Stream<Arguments> scaledNumbers() {
        return Stream.of(
                Arguments.of(ByteTag.valueOf((byte) -12), 1.0D, "-12b"),
                Arguments.of(ByteTag.valueOf((byte) 5), 2.0D, "10b"),
                Arguments.of(ShortTag.valueOf((short) 6), 2.0D, "12s"),
                Arguments.of(IntTag.valueOf(7), 0.5D, "4"),
                Arguments.of(IntTag.valueOf(7), 0.0D, "0"),
                Arguments.of(LongTag.valueOf(8L), -2.0D, "-16L"),
                Arguments.of(FloatTag.valueOf(1.25F), 2.0D, "2.5f"),
                Arguments.of(DoubleTag.valueOf(-1.25D), 2.0D, "-2.5d"),
                // Too big for the original type
                Arguments.of(ByteTag.valueOf((byte) 100), 10.0D, "1000s"),
                Arguments.of(ByteTag.valueOf((byte) -100), 1000.0D, "-100000"),
                Arguments.of(IntTag.valueOf(Integer.MAX_VALUE), 2.0D, "4294967294L"),
                Arguments.of(FloatTag.valueOf(Float.MAX_VALUE), 2.0D, (2.0D * Float.MAX_VALUE) + "d")
        );
    }

    @Test
    void bigLongsStayExactWithoutScale() {
        assertEquals("9223372036854775807L", NbtNumbers.format(LongTag.valueOf(Long.MAX_VALUE), 1.0D));
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void invalidScalesCountAsOne(double scale) {
        assertEquals("5b", NbtNumbers.format(ByteTag.valueOf((byte) 5), scale));
    }

}
