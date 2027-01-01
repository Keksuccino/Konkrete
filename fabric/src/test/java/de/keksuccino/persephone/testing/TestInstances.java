package de.keksuccino.persephone.testing;

import sun.misc.Unsafe;
import java.lang.reflect.Field;

/**
 * Creates objects of Minecraft that normally need the running game, and accesses their private fields.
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

    /**
     * @param object NULL for static fields.
     */
    public static void setField(Class<?> owner, String name, Object object, Object value) {
        try {
            findField(owner, name).set(object, value);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * @param object NULL for static fields.
     */
    public static Object getField(Class<?> owner, String name, Object object) {
        try {
            return findField(owner, name).get(object);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Field findField(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

}
