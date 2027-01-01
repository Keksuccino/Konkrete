package de.keksuccino.persephone.hud.weave;

import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Finds the own graphics objects of mods, like the one of MaLiLib. They extend the one of Minecraft or have it in a field, and many methods only get them and not the one of Minecraft. Without this, everything
 * that a mod draws with such a library would look like the library draws it.
 *
 * <p>This has to run before the first class of a mod gets loaded, because the classes that use a wrapper can get loaded before the wrapper itself.</p>
 */
final class GraphicsWrapperScan {

    private final GraphicsTypes types = new GraphicsTypes();
    private final Set<String> wrappers = new HashSet<>();

    private GraphicsWrapperScan() {
    }

    /**
     * Runs in one thread on purpose. The calling thread holds the lock of the class loader, so other threads that need a class from there would wait forever.
     *
     * @return The internal names of all wrappers.
     */
    @NotNull
    static Set<String> findWrappers(@NotNull Collection<Path> classRoots, @NotNull GraphicsWrapperCache cache) {
        Set<String> wrappers = new HashSet<>();
        for (Path root : classRoots) {
            try {
                wrappers.addAll(findWrappers(root, cache));
            } catch (IOException | RuntimeException ex) {
                // A broken JAR is the problem of the mod loader
                HudWeaving.logFailure("search for graphics objects in " + root.getFileName(), ex);
            }
        }
        cache.save();
        return wrappers;
    }

    @NotNull
    private static Set<String> findWrappers(@NotNull Path root, @NotNull GraphicsWrapperCache cache) throws IOException {
        GraphicsWrapperScan scan = new GraphicsWrapperScan();
        // Folders only exist in development environments, where the classes change all the time
        if (Files.isDirectory(root)) {
            scan.scanDirectory(root);
            return scan.wrappers;
        }
        // JARs inside of other ones can be on a virtual file system, which ZipFile can't open
        if (!Files.isRegularFile(root) || (root.getFileSystem() != FileSystems.getDefault())) return Set.of();
        String key = GraphicsWrapperCache.createKey(root);
        Set<String> known = cache.get(key);
        if (known != null) return known;
        scan.scanJar(root);
        cache.put(key, scan.wrappers);
        return scan.wrappers;
    }

    private void scanDirectory(@NotNull Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>)files.filter(path -> path.toString().endsWith(".class"))::iterator) this.scanClass(Files.readAllBytes(file));
        }
    }

    private void scanJar(@NotNull Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();) {
                ZipEntry entry = entries.nextElement();
                if (!entry.getName().endsWith(".class")) continue;
                try (InputStream in = zip.getInputStream(entry)) {
                    this.scanClass(in.readAllBytes());
                }
            }
        }
    }

    private void scanClass(@NotNull byte[] classFile) {
        if (!this.types.isMentionedIn(classFile)) return;
        ClassReader reader = new ClassReader(classFile);
        String name = reader.getClassName();
        if (GraphicsTypes.GRAPHICS.equals(reader.getSuperName())) {
            this.wrappers.add(name);
            return;
        }
        reader.accept(new ClassVisitor(Opcodes.ASM9) {

            @Override
            public FieldVisitor visitField(int access, String fieldName, String descriptor, String signature, Object value) {
                // Lambdas and inner classes also have fields for what they use, but these are synthetic
                boolean own = (access & (Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC)) == 0;
                if (own && descriptor.equals("L" + GraphicsTypes.GRAPHICS + ";")) GraphicsWrapperScan.this.wrappers.add(name);
                return null;
            }

        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

}
