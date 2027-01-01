package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The client classes of one game, read as plain bytes from its jars.<br>
 * No class of the game ever gets loaded or initialized, so this also works for the patched game of another loader,
 * which can't be on the classpath of the tests.
 */
final class GameClasses {

    /** Only code in these packages can draw into the HUD. Everything else is the server side or a library. */
    private static final List<String> CLIENT_PACKAGES = List.of("net/minecraft/client/", "com/mojang/blaze3d/", "net/neoforged/neoforge/client/", "net/fabricmc/fabric/");

    private static final Pattern ANONYMOUS_CLASS = Pattern.compile("\\$\\d+$");

    private final Map<String, ClassNode> classes;
    private final Map<String, Set<String>> directSubclasses = new HashMap<>();
    private final Set<String> resources = new TreeSet<>();

    /**
     * Reads the client classes of the game.
     *
     * @param jars The jars of the game and its loader. Classes in earlier jars win.
     */
    GameClasses(@NotNull List<Path> jars) {
        Map<String, byte[]> files = new HashMap<>();
        for (Path jar : jars) this.readJar(jar, files);
        this.classes = files.entrySet().parallelStream().collect(Collectors.toConcurrentMap(Map.Entry::getKey, file -> parse(file.getValue())));
        for (ClassNode node : this.classes.values()) {
            if (node.superName != null) this.directSubclasses.computeIfAbsent(node.superName, key -> new LinkedHashSet<>()).add(node.name);
            for (String parent : node.interfaces) this.directSubclasses.computeIfAbsent(parent, key -> new LinkedHashSet<>()).add(node.name);
        }
    }

    /** Finds the jar with the first of the given classes that is on the classpath, without loading the class. */
    @NotNull
    static Path jarOf(@NotNull String... classFiles) {
        for (String file : classFiles) {
            URL url = GameClasses.class.getClassLoader().getResource(file);
            if (url == null) continue;
            try {
                if (url.openConnection() instanceof JarURLConnection connection) return Path.of(connection.getJarFileURL().toURI());
            } catch (IOException | URISyntaxException ex) {
                throw new IllegalStateException("Failed to find the jar of " + url, ex);
            }
        }
        throw new IllegalStateException("Not in a jar on the classpath: " + String.join(", ", classFiles));
    }

    private void readJar(@NotNull Path jar, @NotNull Map<String, byte[]> files) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : Collections.list(zip.entries())) {
                String name = entry.getName();
                if (name.endsWith(".class")) {
                    if (!isClientClass(name)) continue;
                    String className = name.substring(0, name.length() - ".class".length());
                    if (files.containsKey(className)) continue;
                    try (InputStream in = zip.getInputStream(entry)) {
                        files.put(className, in.readAllBytes());
                    }
                } else if (name.startsWith("assets/") && !entry.isDirectory()) {
                    this.resources.add(name);
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to read the game jar " + jar, ex);
        }
    }

    static boolean isClientClass(@NotNull String name) {
        return CLIENT_PACKAGES.stream().anyMatch(name::startsWith);
    }

    private static ClassNode parse(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
    }

    @NotNull
    Collection<ClassNode> all() {
        return this.classes.values();
    }

    @Nullable
    ClassNode get(@NotNull String name) {
        return this.classes.get(name);
    }

    @NotNull
    Set<String> resources() {
        return this.resources;
    }

    /** Finds the class that really contains the code of a method, by going up from the given class. */
    @Nullable
    MethodId resolve(@NotNull String owner, @NotNull String name, @NotNull String descriptor) {
        for (ClassNode node = this.classes.get(owner); node != null; node = node.superName == null ? null : this.classes.get(node.superName)) {
            if (findMethod(node, name, descriptor) != null) return new MethodId(node.name, name, descriptor);
        }
        return this.resolveInterface(owner, name, descriptor);
    }

    @Nullable
    private MethodId resolveInterface(@NotNull String owner, @NotNull String name, @NotNull String descriptor) {
        ClassNode node = this.classes.get(owner);
        if (node == null) return null;
        for (String parent : node.interfaces) {
            ClassNode parentNode = this.classes.get(parent);
            if (parentNode == null) continue;
            if (findMethod(parentNode, name, descriptor) != null) return new MethodId(parent, name, descriptor);
            MethodId inherited = this.resolveInterface(parent, name, descriptor);
            if (inherited != null) return inherited;
        }
        return node.superName == null ? null : this.resolveInterface(node.superName, name, descriptor);
    }

    /** Finds every method with code that a call can end up in, overrides in subclasses included. */
    @NotNull
    List<MethodId> targets(@NotNull String owner, @NotNull String name, @NotNull String descriptor, boolean virtual) {
        Set<MethodId> targets = new LinkedHashSet<>();
        MethodId declared = this.resolve(owner, name, descriptor);
        if (declared != null && this.hasCode(declared)) targets.add(declared);
        if (virtual) {
            for (String subclass : this.subclasses(owner)) {
                MethodId override = new MethodId(subclass, name, descriptor);
                if (this.hasCode(override)) targets.add(override);
            }
        }
        return new ArrayList<>(targets);
    }

    /** Gets all direct and indirect subclasses, without the class itself. */
    @NotNull
    Set<String> subclasses(@NotNull String name) {
        Set<String> found = new LinkedHashSet<>();
        this.collectSubclasses(name, found);
        return found;
    }

    private void collectSubclasses(@NotNull String name, @NotNull Set<String> found) {
        for (String subclass : this.directSubclasses.getOrDefault(name, Set.of())) {
            if (found.add(subclass)) this.collectSubclasses(subclass, found);
        }
    }

    boolean isSubclass(@NotNull String name, @NotNull String parent) {
        if (name.equals(parent)) return true;
        ClassNode node = this.classes.get(name);
        if (node == null) return false;
        if (node.superName != null && this.isSubclass(node.superName, parent)) return true;
        for (String iface : node.interfaces) {
            if (this.isSubclass(iface, parent)) return true;
        }
        return false;
    }

    /** If a method is the body of a lambda. The compiler creates these, and their names depend on the order of the code. */
    boolean isLambdaBody(@NotNull MethodId id) {
        MethodNode method = this.method(id);
        return method != null && (method.access & (Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE)) == Opcodes.ACC_SYNTHETIC;
    }

    static boolean isAnonymous(@NotNull String className) {
        return ANONYMOUS_CLASS.matcher(className).find();
    }

    boolean hasCode(@NotNull MethodId id) {
        MethodNode method = this.method(id);
        return method != null && (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0;
    }

    @Nullable
    MethodNode method(@NotNull MethodId id) {
        ClassNode node = this.classes.get(id.owner());
        return node == null ? null : findMethod(node, id.name(), id.descriptor());
    }

    /**
     * Gets the name of a class the way snapshots show it: without package, and with dots for nested classes.<br>
     * The numbers of anonymous and local classes depend on their order in the source file, so they never show up.
     */
    @NotNull
    String displayName(@NotNull String internalName) {
        String name = internalName.substring(internalName.lastIndexOf('/') + 1);
        int nested = name.lastIndexOf('$');
        if (nested < 0) return name;
        String outer = this.displayName(internalName.substring(0, internalName.lastIndexOf('$')));
        String inner = name.substring(nested + 1).replaceFirst("^\\d+", "");
        if (!inner.isEmpty()) return outer + "." + inner;
        ClassNode node = this.classes.get(internalName);
        if (node == null) return outer + ".<anonymous>";
        return outer + ".<" + this.displayName(node.interfaces.isEmpty() ? node.superName : node.interfaces.getFirst()) + ">";
    }

    @NotNull
    String displayName(@NotNull Type type) {
        return switch (type.getSort()) {
            case Type.ARRAY -> this.displayName(type.getElementType()) + "[]".repeat(type.getDimensions());
            case Type.OBJECT -> this.displayName(type.getInternalName());
            default -> type.getClassName();
        };
    }

    /** Gets a method the way snapshots show it, like {@code Hud.extractTitle(GuiGraphicsExtractor)}. */
    @NotNull
    String displayName(@NotNull MethodId method) {
        String parameters = Arrays.stream(Type.getArgumentTypes(method.descriptor())).map(this::displayName).collect(Collectors.joining(", ", "(", ")"));
        return this.displayName(method.owner()) + "." + method.name() + parameters;
    }

    @Nullable
    static MethodNode findMethod(@NotNull ClassNode node, @NotNull String name, @NotNull String descriptor) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) return method;
        }
        return null;
    }

}
