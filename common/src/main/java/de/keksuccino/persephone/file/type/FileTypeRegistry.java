package de.keksuccino.persephone.file.type;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * All known file types, the ones of {@link FileTypes} and the ones that mods added. Can get used from every thread.
 *
 * <p>If multiple types fit to a file, the one that got registered first wins, so mods can't take over the extensions of the common types.</p>
 */
public final class FileTypeRegistry {

    private static volatile Snapshot snapshot = Snapshot.of(Map.of());

    static {
        FileTypes.getAll().forEach(FileTypeRegistry::register);
    }

    private FileTypeRegistry() {
    }

    /**
     * Can get called at any time. {@link FileTypeGroup#ALL} and the other groups for all types of one kind have the new type right after it.
     *
     * @return The given type.
     * @throws IllegalArgumentException If there is another type with the same ID already.
     */
    @NotNull
    public static synchronized FileType register(@NotNull FileType type) {
        Map<Identifier, FileType> types = new LinkedHashMap<>(snapshot.typesById);
        if (types.putIfAbsent(type.getId(), type) != null) throw new IllegalArgumentException("There is a file type with this ID already: " + type.getId());
        snapshot = Snapshot.of(types);
        return type;
    }

    @Nullable
    public static FileType get(@NotNull Identifier id) {
        return snapshot.typesById.get(id);
    }

    @NotNull
    public static List<FileType> getAll() {
        return snapshot.types;
    }

    @NotNull
    public static List<FileType> getAll(@NotNull MediaKind kind) {
        return snapshot.typesByKind.get(kind);
    }

    /**
     * Never changes, so reading needs no lock.
     */
    private record Snapshot(@NotNull Map<Identifier, FileType> typesById, @NotNull List<FileType> types, @NotNull Map<MediaKind, List<FileType>> typesByKind) {

        @NotNull
        private static Snapshot of(@NotNull Map<Identifier, FileType> typesById) {
            List<FileType> types = List.copyOf(typesById.values());
            Map<MediaKind, List<FileType>> typesByKind = new EnumMap<>(MediaKind.class);
            for (MediaKind kind : MediaKind.values()) {
                typesByKind.put(kind, types.stream().filter(type -> type.getKind() == kind).toList());
            }
            return new Snapshot(typesById, types, typesByKind);
        }

    }

}
