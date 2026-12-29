package de.keksuccino.persephone.media.util;

import org.jetbrains.annotations.ApiStatus;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

/**
 * Reads and writes several bytes of a byte array at once, as one number. By default, the first byte is in the lowest bits of the number (little endian). That's how decoders and blurs work with 8, 4
 * or 2 pixels at the same time. Many file formats need the opposite order.<br>
 * The index is always the position of the first byte, no matter how large the numbers are, and it doesn't have to be a multiple of their size. All accesses check the bounds of the array.<br>
 * The types have to be exact, because Java takes the type of the access from them. So results always need a cast, like {@code (long) LONGS.get(array, index)}, and values for writing need the exact
 * type too, like {@code SHORTS.set(array, index, (short) value)}.
 */
@ApiStatus.Internal
public final class ByteAccess {

    public static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    public static final VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    public static final VarHandle SHORTS = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.LITTLE_ENDIAN);
    public static final VarHandle BIG_ENDIAN_LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);
    public static final VarHandle BIG_ENDIAN_INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    public static final VarHandle BIG_ENDIAN_SHORTS = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);

    private ByteAccess() {
    }

}
