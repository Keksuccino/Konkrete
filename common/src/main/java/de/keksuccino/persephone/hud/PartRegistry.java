package de.keksuccino.persephone.hud;

import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Keeps all parts of the HUD, all changes and all listeners. Parts and changes can get created in every thread, so everything here is safe for that.
 */
final class PartRegistry {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Changes with the same priority apply in the order they got created in, which a stable sort keeps. */
    private static final Comparator<HudChange> CHANGE_ORDER = Comparator.comparingInt(HudChange::getPriority);

    /** Also has parts that don't exist, because someone asked for their ID. */
    private static final Map<Identifier, HudPart> PARTS = new ConcurrentHashMap<>();
    private static final List<HudPart> EXISTING_PARTS = new CopyOnWriteArrayList<>();
    /** IDs that parts had in older versions of their mod. */
    private static final Map<Identifier, Identifier> RENAMED_PARTS = new ConcurrentHashMap<>();
    /** All changes, from the oldest to the newest one. */
    private static final List<HudChange> CHANGES = new CopyOnWriteArrayList<>();
    private static final List<PartListener> FOUND_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<PartListener> CHANGE_LISTENERS = new CopyOnWriteArrayList<>();

    private static final Object LOCK = new Object();
    // These wait for the next frame, because listeners always run in the main thread
    private static Set<HudPart> foundParts = new LinkedHashSet<>();
    private static Set<HudPart> changedParts = new LinkedHashSet<>();

    private PartRegistry() {
    }

    // ---------------------------------------- Parts ----------------------------------------

    @NotNull
    static HudPart get(@NotNull Identifier id) {
        Identifier newId = RENAMED_PARTS.get(id);
        return PARTS.computeIfAbsent((newId != null) ? newId : id, HudPart::new);
    }

    /**
     * Makes a part exist, if it doesn't already.
     *
     * @param parent NULL if it has none
     */
    @NotNull
    static HudPart create(@NotNull Identifier id, @NotNull HudPart.Origin origin, @Nullable HudPart parent) {
        HudPart part = get(id);
        synchronized (LOCK) {
            setParent(part, parent);
            if (part.state.origin != null) {
                part.state.origin = origin;
                return part;
            }
            part.state.origin = origin;
            EXISTING_PARTS.add(part);
            foundParts.add(part);
            PartStorage.onNews();
            for (HudChange change : CHANGES) if (change.getPart() == null) updateFilter(change, part);
        }
        return part;
    }

    static void remove(@NotNull HudPart part) {
        synchronized (LOCK) {
            part.state.origin = null;
            setParent(part, null);
            EXISTING_PARTS.remove(part);
            foundParts.remove(part);
            // The filters get asked again if the part comes back
            part.state.changes = part.state.changes.stream().filter(change -> change.getPart() != null).toList();
        }
    }

    static void setParent(@NotNull HudPart part, @Nullable HudPart parent) {
        synchronized (LOCK) {
            HudPart old = part.state.parent;
            if (old == parent) return;
            if ((parent != null) && parent.state.isPartOf(part.state)) throw new IllegalArgumentException("[PERSEPHONE] " + parent + " can't be the parent of " + part + ", because it already belongs to it!");
            if (old != null) old.state.children = without(old.state.children, part);
            if (parent != null) parent.state.children = with(parent.state.children, part);
            part.state.parent = parent;
        }
    }

    /**
     * Everything that was made for the old ID belongs to the new one from now on.
     */
    static void rename(@NotNull Identifier oldId, @NotNull Identifier newId) {
        synchronized (LOCK) {
            HudPart newPart = get(newId);
            // Without this check, two parts that swapped their IDs would lead to each other
            if (oldId.equals(newPart.getId())) return;
            HudPart oldPart = PARTS.remove(oldId);
            RENAMED_PARTS.put(oldId, newPart.getId());
            RENAMED_PARTS.replaceAll((from, to) -> to.equals(oldId) ? newPart.getId() : to);
            if (oldPart == null) return;
            if (oldPart.exists()) remove(oldPart);
            for (HudPart child : oldPart.getChildren()) setParent(child, null);
            for (HudChange change : oldPart.state.changes) if (change.getPart() == oldPart) moveChange(change, newPart);
            oldPart.state.changes = List.of();
        }
    }

    private static void moveChange(@NotNull HudChange change, @NotNull HudPart newPart) {
        if (findChange(change.getId(), newPart) != null) {
            CHANGES.remove(change);
            return;
        }
        change.setPart(newPart);
        newPart.state.changes = sorted(with(newPart.state.changes, change));
        changedParts.add(newPart);
    }

    @NotNull
    static List<HudPart> getAll() {
        return EXISTING_PARTS;
    }

    // ---------------------------------------- Changes ----------------------------------------

    @NotNull
    static HudChange getChange(@NotNull Identifier id, @NotNull HudPart requestedPart) {
        synchronized (LOCK) {
            // Somebody could have kept the object from before the part got another ID
            HudPart part = get(requestedPart.getId());
            HudChange existing = findChange(id, part);
            if (existing != null) return existing;
            HudChange change = new HudChange(id, part, null);
            CHANGES.add(change);
            part.state.changes = sorted(with(part.state.changes, change));
            return change;
        }
    }

    @Nullable
    private static HudChange findChange(@NotNull Identifier id, @NotNull HudPart part) {
        for (HudChange change : part.state.changes) if (change.getId().equals(id) && (change.getPart() == part)) return change;
        return null;
    }

    @NotNull
    static HudChange getChange(@NotNull Identifier id, @NotNull Predicate<? super HudPart> filter) {
        synchronized (LOCK) {
            HudChange result = null;
            for (HudChange change : CHANGES) if (change.getId().equals(id) && (change.getPart() == null)) result = change;
            if (result == null) {
                result = new HudChange(id, null, filter);
                CHANGES.add(result);
            }
            result.setFilter(filter);
            for (HudPart part : EXISTING_PARTS) updateFilter(result, part);
            return result;
        }
    }

    private static void updateFilter(@NotNull HudChange change, @NotNull HudPart part) {
        boolean applies;
        try {
            applies = change.appliesTo(part);
        } catch (Exception ex) {
            LOGGER.error("[PERSEPHONE] The filter of the HUD change {} failed for {}!", change.getId(), part, ex);
            applies = false;
        }
        boolean applied = part.state.changes.contains(change);
        if (applies == applied) return;
        part.state.changes = applies ? sorted(with(part.state.changes, change)) : without(part.state.changes, change);
        changedParts.add(part);
    }

    @NotNull
    static List<HudChange> getChanges() {
        return CHANGES;
    }

    static void remove(@NotNull HudChange change) {
        synchronized (LOCK) {
            CHANGES.remove(change);
            for (HudPart part : getParts(change)) {
                part.state.changes = without(part.state.changes, change);
                changedParts.add(part);
            }
        }
    }

    static void onChange(@NotNull HudChange change) {
        synchronized (LOCK) {
            changedParts.addAll(getParts(change));
        }
    }

    static void onPriorityChange(@NotNull HudChange change) {
        synchronized (LOCK) {
            for (HudPart part : getParts(change)) part.state.changes = sorted(part.state.changes);
        }
    }

    @NotNull
    private static List<HudPart> getParts(@NotNull HudChange change) {
        if (change.getPart() != null) return List.of(change.getPart());
        return EXISTING_PARTS.stream().filter(part -> part.state.changes.contains(change)).toList();
    }

    // ---------------------------------------- Listeners ----------------------------------------

    @NotNull
    static Runnable onFound(@NotNull Consumer<? super HudPart> action) {
        return addListener(FOUND_LISTENERS, action);
    }

    @NotNull
    static Runnable onChange(@NotNull Consumer<? super HudPart> action) {
        return addListener(CHANGE_LISTENERS, action);
    }

    /**
     * @return Removes the listener again.
     */
    @NotNull
    private static Runnable addListener(@NotNull List<PartListener> listeners, @NotNull Consumer<? super HudPart> action) {
        PartListener listener = new PartListener(action);
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    /**
     * Calls the listeners for all parts that showed up since the last time.
     */
    static void runFoundListeners() {
        Set<HudPart> found;
        synchronized (LOCK) {
            if (foundParts.isEmpty()) return;
            found = foundParts;
            foundParts = new LinkedHashSet<>();
        }
        for (PartListener listener : FOUND_LISTENERS) found.forEach(listener::run);
    }

    /**
     * Calls the listeners for all parts whose changes are different since the last time.
     */
    static void runChangeListeners() {
        Set<HudPart> changed;
        synchronized (LOCK) {
            if (changedParts.isEmpty()) return;
            changed = changedParts;
            changedParts = new LinkedHashSet<>();
        }
        for (PartListener listener : CHANGE_LISTENERS) changed.forEach(listener::run);
    }

    private static final class PartListener {

        private final Consumer<? super HudPart> action;
        private boolean failed;

        private PartListener(@NotNull Consumer<? super HudPart> action) {
            this.action = action;
        }

        private void run(@NotNull HudPart part) {
            try {
                this.action.accept(part);
            } catch (Exception ex) {
                if (!this.failed) LOGGER.error("[PERSEPHONE] A listener for HUD parts failed!", ex);
                this.failed = true;
            }
        }

    }

    // ---------------------------------------- Lists ----------------------------------------

    @NotNull
    private static <T> List<T> with(@NotNull List<T> list, @NotNull T element) {
        List<T> result = new ArrayList<>(list);
        result.add(element);
        return List.copyOf(result);
    }

    @NotNull
    private static <T> List<T> without(@NotNull List<T> list, @NotNull T element) {
        return list.stream().filter(other -> other != element).toList();
    }

    @NotNull
    private static List<HudChange> sorted(@NotNull List<HudChange> changes) {
        return changes.stream().sorted(CHANGE_ORDER).toList();
    }

}
