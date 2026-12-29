package de.keksuccino.persephone.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Moves the entries of lists, and creates, compares and combines lists.
 */
@SuppressWarnings("unused")
public class ListUtils {

    /**
     * Moves the given object to the given index.<br>
     * Does nothing if the given object was not found in the given list.<br><br>
     *
     * If the given index is smaller than 0, the object gets moved to the beginning of the list.<br>
     * If the given index is bigger than the last index of the list, the object gets moved to the end of the list.<br>
     * If the list contains the object multiple times, only the first one gets moved.
     *
     * @param list The list to change.
     * @param object The object to move, which can't be NULL. Gets found with {@link Object#equals(Object)}.
     * @param newIndex The index the object has after moving it.
     * @param <T> The type of the entries.
     */
    public static <T> void changeIndexOf(@NotNull List<T> list, @NotNull T object, int newIndex) {
        if (list.isEmpty()) return;
        if (newIndex < 0) newIndex = 0;
        // The object gets removed first, so the list is one entry shorter when it gets added again
        if (newIndex >= list.size()) newIndex = list.size() - 1;
        int currentIndex = list.indexOf(Objects.requireNonNull(object));
        if (currentIndex == -1) return;
        if (currentIndex == newIndex) return;
        list.remove(object);
        list.add(newIndex, object);
    }

    /**
     * Moves the given object to the given index offset.<br>
     * Does nothing if the given object was not found in the given list.<br><br>
     *
     * If the new index is smaller than 0, the object gets moved to the beginning of the list.<br>
     * If the new index is bigger than the last index of the list, the object gets moved to the end of the list.<br>
     * If the list contains the object multiple times, only the first one gets moved.
     *
     * @param list The list to change.
     * @param object The object to move, which can't be NULL. Gets found with {@link Object#equals(Object)}.
     * @param indexOffset How many places the object moves. Negative numbers move it towards the start of the list.
     * @param <T> The type of the entries.
     */
    public static <T> void offsetIndexOf(@NotNull List<T> list, @NotNull T object, int indexOffset) {
        int currentIndex = list.indexOf(Objects.requireNonNull(object));
        if (currentIndex == -1) return;
        int newIndex = currentIndex + indexOffset;
        changeIndexOf(list, object, newIndex);
    }

    /**
     * Unlike {@link List#getLast()}, this doesn't throw an exception if the list is empty.
     *
     * @param list The list to read.
     * @param <T> The type of the entries.
     * @return The last entry, or NULL if the list is empty.
     */
    @Nullable
    public static <T> T getLast(@NotNull List<T> list) {
        if (list.isEmpty()) return null;
        return list.get(list.size()-1);
    }

    /**
     * Puts the entries of all lists into a new one, in the given order and with duplicates. The given lists stay the same.
     *
     * @param lists The lists to merge.
     * @param <T> The type of the entries.
     * @return A new list that can be changed.
     */
    @SafeVarargs
    public static <T> List<T> mergeLists(@NotNull List<T>... lists) {
        List<T> l = new ArrayList<>();
        for (List<T> list : lists) {
            l.addAll(list);
        }
        return l;
    }

    /**
     * Compares the entries with {@link Object#equals(Object)}. They can be NULL.
     *
     * @param list The list to check.
     * @return If all entries are equal. Also TRUE if the list has less than two entries.
     */
    public static boolean allInListEqual(@NotNull List<?> list) {
        if (list.size() < 2) {
            return true;
        }
        Object first = list.get(0);
        for (Object obj : list.subList(1, list.size())) {
            if (!Objects.equals(obj, first)) return false;
        }
        return true;
    }

    /**
     * Checks if the elements of both lists are equal, but ignores their order.<br>
     * Each occurrence is matched exactly once, so duplicate counts must be equal. List elements may be {@code null}.<br><br>
     *
     * Only uses {@link Object#equals(Object)}, so it also works for objects without a matching {@link Object#hashCode()}. That makes it slow for very long lists.
     *
     * @param list1 The first list, which can't be NULL.
     * @param list2 The second list, which can't be NULL.
     * @param <T> The type of the entries.
     * @return If both lists have the same entries.
     */
    public static <T> boolean contentEqualIgnoreOrder(@NotNull List<T> list1, @NotNull List<T> list2) {
        Objects.requireNonNull(list1);
        Objects.requireNonNull(list2);
        if (list1.size() != list2.size()) {
            return false;
        }
        if (list1 == list2) {
            return true;
        }
        // Keep this equals-based instead of using a frequency map. Callers can have value-equal objects
        // without corresponding hash codes, so a hash-based comparison would reject valid copies.
        boolean[] matchedElements = new boolean[list2.size()];
        for (T obj1 : list1) {
            boolean foundMatch = false;
            int candidateIndex = 0;
            for (T obj2 : list2) {
                if (!matchedElements[candidateIndex] && Objects.equals(obj1, obj2)) {
                    matchedElements[candidateIndex] = true;
                    foundMatch = true;
                    break;
                }
                candidateIndex++;
            }
            if (!foundMatch) {
                return false;
            }
        }
        return true;
    }

    /**
     * Filters the given list and returns it.<br>
     * The filter checks every entry of the given list and if it returns FALSE, the entry will get REMOVED from the list.
     *
     * @param listToFilter The list to filter. Gets changed.
     * @param filter Returns TRUE for all entries that should stay. Must not return NULL.
     * @param <T> The type of the entries.
     * @return The given list, not a new one.
     * @deprecated Use {@link List#removeIf(Predicate)} instead.
     */
    @NotNull
    @Deprecated
    public static <T> List<T> filterList(@NotNull List<T> listToFilter, @NotNull ConsumingSupplier<T, Boolean> filter) {
        List<T> l = new ArrayList<>();
        for (T object : listToFilter) {
            if (filter.get(object)) l.add(object);
        }
        listToFilter.clear();
        listToFilter.addAll(l);
        return listToFilter;
    }

    /**
     * Unlike {@link List#of(Object[])}, the list can be changed and the entries can be NULL.
     *
     * @param entries The entries of the list.
     * @param <T> The type of the entries.
     * @return A new list with the entries.
     */
    @SafeVarargs
    @NotNull
    public static <T> List<T> of(T... entries) {
        return new ArrayList<>(Arrays.asList(entries));
    }

}
