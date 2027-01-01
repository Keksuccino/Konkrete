package de.keksuccino.persephone.hud.weave;

import de.keksuccino.persephone.hud.file.HudFiles;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.Extensions;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Starts everything that adds the markers of {@link de.keksuccino.persephone.hud.trace.HudTrace} to classes while they get loaded. There are two ways a class can get them:
 *
 * <ul>
 *     <li><b>Classes that mixins change</b>, which includes all vanilla classes of the HUD, get them from {@link WeaveExtension}. This is the same on all mod loaders.</li>
 *     <li><b>All other classes of mods</b> get them from {@link #transform}, which every mod loader has to call in its own way.</li>
 * </ul>
 *
 * <p>If something goes wrong, the class stays as it is, and the things it draws get recognized with the help of the stack. So nothing in here is allowed to stop the game.</p>
 */
@ApiStatus.Internal
public final class HudWeaving {

    /** Turns off the markers in classes of mods, to find out if they cause a problem: {@code -Dpersephone.hud.markers=false} */
    private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("persephone.hud.markers"));

    /** The folder is the one of {@code PersephoneDirectories}, which this early code can't use. */
    private static final String CACHE_FILE = "persephone_data/cache/hud_graphics_objects.txt";

    private static final Logger LOGGER = LogManager.getLogger();

    /** Classes that already have markers, with slashes in the names. */
    private static final Set<String> WOVEN_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    @Nullable
    private static volatile ClassBytesWeaver classWeaver;
    @Nullable
    private static volatile ModSources modSources;
    private static volatile HudFiles hudFiles = new HudFiles();

    private HudWeaving() {
    }

    /**
     * Has to get called once, before the first class of Minecraft gets loaded, and after Mixin got started.
     */
    public static synchronized void start() {
        if (!ENABLED) {
            LOGGER.info("[PERSEPHONE] The HUD markers are turned off, so parts of other mods in the HUD can't get recognized exactly.");
            return;
        }
        if (classWeaver != null) return;
        try {
            long startTime = System.nanoTime();
            // The own class loader, because on NeoForge, this is in another JAR than the rest of Persephone
            ModSources mods = ServiceLoader.load(ModSources.class, ModSources.class.getClassLoader()).findFirst().orElseThrow();
            GraphicsTypes graphics = new GraphicsTypes();
            graphics.addAll(GraphicsWrapperScan.findWrappers(mods.getClassRoots(), new GraphicsWrapperCache(mods.getGameDirectory().resolve(CACHE_FILE))));
            HudFiles files = new HudFiles(mods);
            graphics.addSearchedTypes(files.getClassNames());
            HudWeaver weaver = new HudWeaver(graphics, files);
            ClassBytesWeaver bytesWeaver = new ClassBytesWeaver(weaver, graphics, mods);
            bytesWeaver.warmUp();
            addExtension(new WeaveExtension(weaver, graphics, mods));
            modSources = mods;
            hudFiles = files;
            classWeaver = bytesWeaver;
            mods.startTransforming();
            LOGGER.info("[PERSEPHONE] Prepared the HUD markers in {} ms.", (System.nanoTime() - startTime) / 1_000_000L);
        } catch (Exception | LinkageError ex) {
            LOGGER.error("[PERSEPHONE] Failed to prepare the HUD markers, so parts of the HUD can't get recognized exactly!", ex);
        }
    }

    /**
     * Mixin has no official way to add one, so this does the same as MixinExtras.
     */
    private static void addExtension(@NotNull WeaveExtension extension) {
        IMixinTransformer transformer = (IMixinTransformer)MixinEnvironment.getDefaultEnvironment().getActiveTransformer();
        ((Extensions)transformer.getExtensions()).add(extension);
    }

    /**
     * True if the other methods of this class do something.
     */
    public static boolean isActive() {
        return classWeaver != null;
    }

    /**
     * Adds the markers to a class of a mod. Has to run after Mixin changed the class.
     *
     * @param name with dots or slashes
     * @return The changed class, or the same array if there was nothing to change.
     */
    @NotNull
    public static byte[] transform(@NotNull String name, @NotNull byte[] classFile) {
        ClassBytesWeaver weaver = classWeaver;
        if ((weaver == null) || !isClassOfMod(name)) return classFile;
        try {
            byte[] changed = weaver.weave(classFile);
            if (changed != classFile) markAsWoven(name.replace('.', '/'));
            return changed;
        } catch (Exception | LinkageError ex) {
            logFailure("class " + name, ex);
            return classFile;
        }
    }

    /**
     * Checks if {@link #transform(ClassNode)} could change a class, for mod loaders that need to know that before they read it.
     */
    public static boolean canTransform(@NotNull String internalName) {
        ClassBytesWeaver weaver = classWeaver;
        if ((weaver == null) || !isClassOfMod(internalName)) return false;
        try {
            return weaver.canDraw(internalName);
        } catch (Exception | LinkageError ex) {
            logFailure("class " + internalName, ex);
            return false;
        }
    }

    /**
     * Same as {@link #transform(String, byte[])}, for mod loaders that already have the class as object.
     *
     * @param type has to have expanded frames
     * @return False if there was nothing to change.
     */
    public static boolean transform(@NotNull ClassNode type) {
        ClassBytesWeaver weaver = classWeaver;
        if ((weaver == null) || !isClassOfMod(type.name)) return false;
        try {
            boolean changed = weaver.weave(type);
            if (changed) markAsWoven(type.name);
            return changed;
        } catch (Exception | LinkageError ex) {
            logFailure("class " + type.name, ex);
            return false;
        }
    }

    private static boolean isClassOfMod(@NotNull String name) {
        String internalName = name.replace('.', '/');
        // Persephone knows its own things already
        return !internalName.startsWith("net/minecraft/") && !internalName.startsWith("com/mojang/") && !internalName.startsWith("de/keksuccino/persephone/") && !WOVEN_CLASSES.contains(internalName);
    }

    static void markAsWoven(@NotNull String internalName) {
        WOVEN_CLASSES.add(internalName);
    }

    /**
     * Finds out which mod has a class.
     *
     * @return NULL if it isn't from a mod, or if nobody knows that.
     */
    @Nullable
    public static String getModOfClass(@NotNull Class<?> type) {
        ModSources mods = modSources;
        String modId = (mods != null) ? mods.getModOfClass(type.getName().replace('.', '/')) : ModSources.UNKNOWN_MOD;
        return (modId.equals(ModSources.UNKNOWN_MOD) || modId.equals(ModSources.MINECRAFT)) ? null : modId;
    }

    /**
     * @return True if the first mod depends on the second one or contains it.
     */
    public static boolean needs(@NotNull String modId, @NotNull String otherModId) {
        ModSources mods = modSources;
        return (mods != null) && mods.needs(modId, otherModId);
    }

    /**
     * Returns the HUD files of all mods. Empty if the markers are turned off, because they only work together.
     */
    @NotNull
    public static HudFiles getHudFiles() {
        return hudFiles;
    }

    /**
     * How many classes have markers, for debug views.
     */
    public static int getWovenClassCount() {
        return WOVEN_CLASSES.size();
    }

    /**
     * Logs every problem only once. They never stop the game, but the parts that the class draws can't get recognized exactly.
     */
    static void logFailure(@NotNull String where, @NotNull Throwable ex) {
        if (FAILED.add(where)) LOGGER.warn("[PERSEPHONE] Failed to add HUD markers ({}). It still works as usual, but Persephone could recognize its parts of the HUD less exactly.", where, ex);
    }

}
