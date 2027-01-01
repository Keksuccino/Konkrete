package de.keksuccino.persephone.hud.find;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

/**
 * All known parts of one mod, also the ones of earlier sessions.
 */
final class ModParts {

    /** No mod has that many. This is only for the ones that create new IDs all the time. */
    private static final int MAX_PARTS = 256;

    final String modId;
    /** Changes with every update of the mod. */
    private final String version;
    final List<PartRecord> records = new ArrayList<>();
    /** Classes that have more than one object, and nothing stable tells these objects apart. */
    final Set<String> ambiguousClasses = new TreeSet<>();

    ModParts(@NotNull String modId, @NotNull String version) {
        this.modId = modId;
        this.version = version;
    }

    /**
     * False if the part was only there in another version of the mod.
     */
    boolean isCurrent(@NotNull PartRecord record) {
        return record.version.equals(this.version);
    }

    /**
     * @param parent only matters for {@link PartRecord.Kind#METHODS}, because objects stay the same no matter where they get drawn
     */
    @Nullable
    PartRecord find(@NotNull PartRecord.Kind kind, @NotNull String key, @Nullable PartRecord parent) {
        PartRecord record = this.search(kind, key, parent);
        if (record != null) record.version = this.version;
        return record;
    }

    /**
     * Same as {@link #find}, but the part doesn't count as seen.
     */
    @Nullable
    PartRecord search(@NotNull PartRecord.Kind kind, @NotNull String key, @Nullable PartRecord parent) {
        for (PartRecord record : this.records) if (isCandidate(record, kind, parent) && record.keys.contains(key)) return record;
        return null;
    }

    boolean hasChildren(@NotNull PartRecord parent) {
        return this.records.stream().anyMatch(record -> record.parent == parent);
    }

    private static boolean isCandidate(@NotNull PartRecord record, @NotNull PartRecord.Kind kind, @Nullable PartRecord parent) {
        return (record.kind == kind) && ((kind != PartRecord.Kind.METHODS) || (record.parent == parent));
    }

    @Nullable
    PartRecord findOrCreate(@NotNull PartRecord.Kind kind, @NotNull String key, @Nullable PartRecord parent, @NotNull Supplier<List<String>> names) {
        PartRecord record = this.find(kind, key, parent);
        return (record != null) ? record : this.create(kind, Set.of(key), parent, names.get());
    }

    /**
     * @param names see {@link PartNamer#createId}
     * @return NULL if there are too many parts.
     */
    @Nullable
    PartRecord create(@NotNull PartRecord.Kind kind, @NotNull Set<String> keys, @Nullable PartRecord parent, @NotNull List<String> names) {
        PartRecord record = this.findRenamed(kind, parent, names.getFirst());
        if (record != null) {
            record.keys.clear();
            record.keys.addAll(keys);
        } else {
            if (this.records.size() >= MAX_PARTS) return null;
            record = new PartRecord(kind, keys, PartNamer.createId(this.modId, names, id -> this.records.stream().anyMatch(other -> other.id.equals(id))), parent, this.version);
            this.records.add(record);
        }
        record.version = this.version;
        return record;
    }

    /**
     * Updates of mods rename classes and methods. So if something new would get the name of something that is gone, it's most likely the same thing.
     */
    @Nullable
    private PartRecord findRenamed(@NotNull PartRecord.Kind kind, @Nullable PartRecord parent, @NotNull String name) {
        if (name.equals(PartNamer.NAMELESS)) return null;
        for (PartRecord record : this.records) if (isCandidate(record, kind, parent) && record.id.equals(this.modId + ":" + name) && !this.isCurrent(record)) return record;
        return null;
    }

    /**
     * Remembers that a class has more than one object. What they draw belongs to the part around them from now on.
     *
     * @return False if that's nothing new.
     */
    boolean addAmbiguousClass(@NotNull String type) {
        if (!this.ambiguousClasses.add(type)) return false;
        PartRecord record = this.find(PartRecord.Kind.CLASS, type, null);
        if (record == null) return true;
        this.records.remove(record);
        for (PartRecord other : this.records) if (other.parent == record) other.parent = record.parent;
        return true;
    }

    boolean isAmbiguousClass(@NotNull String type) {
        return this.ambiguousClasses.contains(type);
    }

}
