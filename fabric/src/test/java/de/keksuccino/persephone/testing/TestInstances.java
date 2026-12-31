package de.keksuccino.persephone.testing;

import sun.misc.Unsafe;
import java.lang.reflect.Field;

/**
 * Creates objects of Minecraft that normally need the running game.
 */
public final class TestInstances {

    private TestInstances() {
    }

    /**
     * Skips the constructor, so all fields are 0, FALSE or NULL.
     */
    public static <T> T allocate(Class<T> type) {
        try {
            Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
            unsafe.setAccessible(true);
            return type.cast(((Unsafe)unsafe.get(null)).allocateInstance(type));
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

}
