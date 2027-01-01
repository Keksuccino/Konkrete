package de.keksuccino.persephone.hud.file;

import de.keksuccino.persephone.hud.weave.ModSources;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads the classes that HUD files mention. It never loads them, because that would be too early for most mods.
 */
final class ModClasses {

    private final ModSources mods;
    /** An empty value means that the class isn't from a mod. */
    private final Map<String, Optional<ClassNode>> classes = new ConcurrentHashMap<>();

    ModClasses(@NotNull ModSources mods) {
        this.mods = mods;
    }

    /**
     * @param name with dots
     * @return The class without the code of its methods, or NULL if it isn't from a mod.
     */
    @Nullable
    ClassNode get(@NotNull String name) {
        return this.classes.computeIfAbsent(name, this::read).orElse(null);
    }

    @NotNull
    private Optional<ClassNode> read(@NotNull String name) {
        try (InputStream in = this.mods.openClass(name.replace('.', '/'))) {
            if (in == null) return Optional.empty();
            ClassNode type = new ClassNode();
            new ClassReader(in).accept(type, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return Optional.of(type);
        } catch (IOException ex) {
            throw new UncheckedIOException("[PERSEPHONE] Failed to read the class " + name + "!", ex);
        }
    }

    /**
     * Finds the real name of a class. IntelliJ writes a dot before the name of a nested class, but Java uses a dollar sign there.
     *
     * @return NULL if there is no such class.
     */
    @Nullable
    String findRealName(@NotNull String name) {
        String realName = name;
        while (this.get(realName) == null) {
            int dot = realName.lastIndexOf('.');
            if (dot < 0) return null;
            realName = realName.substring(0, dot) + "$" + realName.substring(dot + 1);
        }
        return realName;
    }

    /**
     * Returns the super class and the interfaces of a class, with dots in the names.
     */
    @NotNull
    List<String> getParents(@NotNull ClassNode type) {
        List<String> parents = new ArrayList<>();
        if (type.superName != null) parents.add(type.superName.replace('/', '.'));
        for (String name : type.interfaces) parents.add(name.replace('/', '.'));
        return parents;
    }

    /**
     * Counts how many steps there are from a class to one that it extends or implements.
     *
     * @return 0 if it's the same class, or -1 if they have nothing to do with each other.
     */
    int getDistance(@NotNull String name, @NotNull String parent) {
        if (name.equals(parent)) return 0;
        ClassNode type = this.get(name);
        if (type == null) return -1;
        int shortest = -1;
        for (String next : this.getParents(type)) {
            int distance = this.getDistance(next, parent);
            if ((distance >= 0) && ((shortest < 0) || (distance < shortest))) shortest = distance + 1;
        }
        return shortest;
    }

}
