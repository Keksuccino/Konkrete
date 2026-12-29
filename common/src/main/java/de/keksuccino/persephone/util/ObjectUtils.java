package de.keksuccino.persephone.util;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Creates objects, and checks or reads many objects at once.
 */
@SuppressWarnings("unused")
public class ObjectUtils {

    /**
     * Creates an object with multiple lines of code where Java only allows a single expression, for example in a field or as an argument:
     *
     * <pre>{@code
     * private static final List<String> NAMES = ObjectUtils.build(() -> {
     *     List<String> names = new ArrayList<>(DEFAULT_NAMES);
     *     names.add("custom");
     *     return names;
     * });
     * }</pre>
     *
     * @param builder Creates the object. Runs right away and only once.
     * @param <T> The type of the object.
     * @return The object from the builder.
     */
    public static <T> T build(@NotNull Supplier<T> builder) {
        return builder.get();
    }

    /**
     * Stops at the first object that doesn't pass the check.
     *
     * @param objects The objects to check.
     * @param checkFor The check, which must not return NULL.
     * @param <T> The type of the objects.
     * @return If the check is TRUE for all objects. Also TRUE if the list is empty.
     */
    public static <T> boolean isTrueForAll(List<T> objects, ConsumingSupplier<T, Boolean> checkFor) {
        for (T object : objects) {
            if (!checkFor.get(object)) return false;
        }
        return true;
    }

    /**
     * Stops at the first object that passes the check.
     *
     * @param objects The objects to check.
     * @param checkFor The check, which must not return NULL.
     * @param <T> The type of the objects.
     * @return If the check is FALSE for all objects. Also TRUE if the list is empty.
     */
    public static <T> boolean isFalseForAll(List<T> objects, ConsumingSupplier<T, Boolean> checkFor) {
        for (T object : objects) {
            if (checkFor.get(object)) return false;
        }
        return true;
    }

    /**
     * Checks if all objects have the same result. The check can run twice for the same object.
     *
     * @param objects The objects to check.
     * @param checkFor The check, which must not return NULL.
     * @param <T> The type of the objects.
     * @return If the check is TRUE for all objects, or FALSE for all of them. Also TRUE if the list is empty.
     */
    public static <T> boolean isTrueOrFalseForAll(List<T> objects, ConsumingSupplier<T, Boolean> checkFor) {
        return isTrueForAll(objects, checkFor) || isFalseForAll(objects, checkFor);
    }


    /**
     * Gets the same field/method value of all given objects and returns them as a list.
     *
     * @param getType The type of the values. Only tells the compiler which type the list has, nothing gets checked or converted.
     * @param objects The objects to get the values from.
     * @param getter Gets the value of one object. Can return NULL.
     * @param <O> The type of the objects.
     * @param <F> The type of the values.
     * @return A new list with one value for every object, in the same order. It can be changed.
     */
    @NotNull
    public static <O, F> List<F> getOfAll(Class<? extends F> getType, List<O> objects, ConsumingSupplier<O, F> getter) {
        List<F> l = new ArrayList<>();
        for (O obj : objects) {
            l.add(getter.get(obj));
        }
        return l;
    }

    /**
     * Like {@link #getOfAll(Class, List, ConsumingSupplier)}, but for objects and values of any type.
     *
     * @param objects The objects to get the values from.
     * @param getter Gets the value of one object. Can return NULL.
     * @return A new list with one value for every object, in the same order. It can be changed.
     */
    @NotNull
    public static List<Object> getOfAllUnsafe(List<Object> objects, ConsumingSupplier<Object, Object> getter) {
        return getOfAll(Object.class, objects, getter);
    }

}
