package de.keksuccino.persephone.hud.weave;

import de.keksuccino.persephone.hud.file.HudFilePart;
import de.keksuccino.persephone.hud.file.HudFiles;
import de.keksuccino.persephone.hud.file.ObjectExpression;
import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.hud.trace.TraceInstances;
import de.keksuccino.persephone.hud.trace.TraceMarker;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Adds the markers of {@link HudTrace} to all methods of a class that can draw something. This is how Persephone knows which mod draws what, and which draws belong together, without any help of the mods.
 *
 * <p>A method gets markers if one of its parameters can draw, see {@link GraphicsTypes}, or if it draws something itself. Everything else about the method stays the same, so it still does exactly what its mod
 * wants. These methods get markers:</p>
 * <ul>
 *     <li>In the vanilla classes that draw the HUD: all of these methods.</li>
 *     <li>In all other vanilla classes: only what mixins of mods added. Vanilla's own methods there help everybody to draw, so they say nothing about who does it.</li>
 *     <li>In classes of mods: all of these methods.</li>
 * </ul>
 */
final class HudWeaver {

    private static final String MINECRAFT_PREFIX = "net/minecraft/";
    private static final String GUI_PREFIX = "net/minecraft/client/gui/";
    private static final String CHAT_CLASS = GUI_PREFIX + "components/ChatComponent";
    private static final String PERSEPHONE_PREFIX = "de.keksuccino.persephone.";
    /** The vanilla classes that draw the HUD. {@code MixinHudClasses} has to list them too, because classes without a mixin never get here. */
    private static final Set<String> HUD_CLASSES = Set.of(
            GUI_PREFIX + "Hud",
            GUI_PREFIX + "Gui",
            CHAT_CLASS,
            GUI_PREFIX + "components/PlayerTabOverlay",
            GUI_PREFIX + "components/BossHealthOverlay",
            GUI_PREFIX + "components/SubtitleOverlay",
            GUI_PREFIX + "components/DebugScreenOverlay",
            GUI_PREFIX + "components/spectator/SpectatorGui",
            GUI_PREFIX + "components/toasts/ToastManager",
            GUI_PREFIX + "components/toasts/ToastManager$ToastInstance",
            GUI_PREFIX + "contextualbar/ContextualBar",
            GUI_PREFIX + "contextualbar/ExperienceBar",
            GUI_PREFIX + "contextualbar/LocatorBar",
            GUI_PREFIX + "contextualbar/JumpableVehicleBar");
    /** Calls that mixins added to a vanilla method count from here, so the vanilla ones keep their numbers. */
    private static final int FIRST_ADDED_SITE = HudTrace.FIRST_ADDED_SITE;
    /** The JVM only allows 64 KB of code per method. Markers make it longer, so very long methods stay as they are. */
    private static final int MAX_INSTRUCTIONS = 12000;
    /** For methods that only draw one thing. */
    private static final int NO_ARGUMENT = -1;

    private final GraphicsTypes graphics;
    private final HudFiles hudFiles;

    HudWeaver(@NotNull GraphicsTypes graphics, @NotNull HudFiles hudFiles) {
        this.graphics = graphics;
        this.hudFiles = hudFiles;
    }

    /**
     * Every vanilla class that draws the HUD, with slashes in the name.
     */
    @NotNull
    static Set<String> getHudClasses() {
        return HUD_CLASSES;
    }

    /**
     * @param type has to have expanded frames
     * @param modId the mod that has the class. Methods of mixins belong to the mod of the mixin instead.
     * @param vanillaCalls the calls of the class before mixins changed it, or NULL if it isn't a vanilla class
     * @return False if nothing got changed.
     */
    boolean weave(@NotNull ClassNode type, @NotNull String modId, @Nullable VanillaCalls vanillaCalls) {

        if (!this.canDraw(type)) return false;

        MergedMethods merged = new MergedMethods(type);
        boolean vanilla = type.name.startsWith(MINECRAFT_PREFIX);
        boolean helper = vanilla && !HUD_CLASSES.contains(type.name);

        // Everything gets planned before the first change, because the markers would count as calls
        Map<MethodNode, MarkedMethod> marked = new LinkedHashMap<>();
        for (MethodNode method : type.methods) {
            if (!canHaveMarkers(method)) continue;
            if (isOwnCode(method)) continue;
            String mixinClass = MergedMethods.getMixinClass(method);
            if ((mixinClass != null) ? !MergedMethods.isForwarding(method) : (!helper && this.canDraw(type, method))) marked.put(method, this.createMarker(type, method, modId, mixinClass, helper, merged, vanillaCalls));
        }
        Map<MethodNode, Integer> bridges = new LinkedHashMap<>();
        for (MethodNode method : type.methods) {
            MethodNode original = MergedMethods.isBridge(method) ? merged.getBridgedMethod(method) : null;
            // Code before the constructor of the super class can't be inside of a handler for exceptions, and nothing draws there
            if ((original == null) || original.name.startsWith("<")) continue;
            if (!marked.containsKey(original)) marked.put(original, this.createMarker(type, original, modId, MergedMethods.getMixinClass(original), helper, merged, vanillaCalls));
            bridges.put(method, this.createBridgeKey(type, method, original, marked.get(original).id(), vanillaCalls));
        }
        if (marked.isEmpty()) return false;

        for (MethodNode method : type.methods) {
            boolean original = MergedMethods.getMixinClass(method) == null;
            if (method.name.startsWith("<") || MergedMethods.isBridge(method) || isOwnCode(method) || (helper && original) || (method.instructions.size() > MAX_INSTRUCTIONS)) continue;
            this.markCalls(method, original ? vanillaCalls : null);
        }
        marked.forEach((method, marker) -> {
            if (marker.instanceArgument() == NO_ARGUMENT) MethodMarkers.mark(method, marker.id());
            else MethodMarkers.mark(method, marker.id(), marker.instanceArgument());
        });
        bridges.forEach(MethodMarkers::markOriginal);
        return true;

    }

    /**
     * Mixins change thousands of classes, for example entities that tick all the time. Only classes that draw something get markers.
     */
    private boolean canDraw(@NotNull ClassNode type) {
        for (MethodNode method : type.methods) {
            if (this.graphics.isParameterOf(method.desc) || (this.hudFiles.getPartOfMethod(toSourceName(type), method.name, method.desc) != null)) return true;
            for (AbstractInsnNode instruction : method.instructions) if (this.graphics.isDrawCall(instruction)) return true;
        }
        return false;
    }

    private boolean canDraw(@NotNull ClassNode type, @NotNull MethodNode method) {
        if (this.graphics.isParameterOf(method.desc) || (this.hudFiles.getPartOfMethod(toSourceName(type), method.name, method.desc) != null)) return true;
        // The graphics object can also come from a field. Own graphics objects of mods call themselves all the time, which says nothing.
        if (this.graphics.contains(type.name)) return false;
        for (AbstractInsnNode instruction : method.instructions) if (this.graphics.isDrawCall(instruction)) return true;
        return false;
    }

    /**
     * True for the methods of Persephone's own mixins. <b>They must stay exactly as they are</b>, also the calls in them. They run right when something gets drawn and read {@link HudTrace#site}, so a marked call in
     * there would replace the number that they want to read.
     */
    private static boolean isOwnCode(@NotNull MethodNode method) {
        String mixinClass = MergedMethods.getMixinClass(method);
        return (mixinClass != null) && mixinClass.startsWith(PERSEPHONE_PREFIX);
    }

    private static boolean canHaveMarkers(@NotNull MethodNode method) {
        // The compiler creates bridge methods for generic types, which only call the real method
        if (((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE | Opcodes.ACC_BRIDGE)) != 0) || method.name.startsWith("<")) return false;
        if (MergedMethods.isBridge(method) || MergedMethods.isWrappedCode(method) || (method.instructions.size() > MAX_INSTRUCTIONS)) return false;
        for (AbstractInsnNode instruction : method.instructions) if ((instruction instanceof MethodInsnNode) || (instruction instanceof InvokeDynamicInsnNode)) return true;
        return false;
    }

    // ---------------------------------------- Markers ----------------------------------------

    @NotNull
    private MarkedMethod createMarker(@NotNull ClassNode type, @NotNull MethodNode method, @NotNull String modId, @Nullable String mixinClass, boolean helper, @NotNull MergedMethods merged, @Nullable VanillaCalls vanillaCalls) {
        String typeName = toSourceName(type);
        String sourceName = merged.getSourceName(method);
        if (mixinClass != null) {
            String mixinMod = MergedMethods.getMixinMod(method);
            ObjectExpression onePer = this.findOnePer(mixinClass, sourceName, method);
            return register(new TraceMarker(TraceMarker.Kind.MIXIN, mixinMod, mixinClass, sourceName, method.desc, List.of(), onePer), (onePer != null) ? onePer.argument() : NO_ARGUMENT);
        }
        if (type.name.startsWith(MINECRAFT_PREFIX)) {
            // Some mods draw the chat more than once, with other messages in it
            boolean chat = type.name.equals(CHAT_CLASS) && !isStatic(method);
            List<TraceMarker.CallSite> callSites = (vanillaCalls != null) ? vanillaCalls.getCallSites(method) : List.of();
            return register(new TraceMarker(helper ? TraceMarker.Kind.HELPER : TraceMarker.Kind.VANILLA, ModSources.MINECRAFT, typeName, sourceName, method.desc, callSites, chat ? TraceInstances.AUTOMATIC : null), chat ? 0 : NO_ARGUMENT);
        }
        ObjectExpression onePer = this.findOnePer(typeName, sourceName, method);
        if (onePer != null) return register(new TraceMarker(TraceMarker.Kind.MOD, modId, typeName, sourceName, method.desc, List.of(), onePer), onePer.argument());
        // The code of a lambda always belongs to the same thing as the method that created it
        boolean hasObject = !isStatic(method) && ((method.access & Opcodes.ACC_SYNTHETIC) == 0);
        return register(new TraceMarker(TraceMarker.Kind.MOD, modId, typeName, sourceName, method.desc, List.of(), hasObject ? TraceInstances.AUTOMATIC : null), hasObject ? 0 : NO_ARGUMENT);
    }

    @NotNull
    private static MarkedMethod register(@NotNull TraceMarker marker, int instanceArgument) {
        return new MarkedMethod(HudTrace.register(marker), instanceArgument);
    }

    /**
     * Returns what tells apart the things that the method draws, if a HUD file says something about that.
     */
    @Nullable
    private ObjectExpression findOnePer(@NotNull String className, @NotNull String sourceName, @NotNull MethodNode method) {
        HudFilePart part = this.hudFiles.getPartOfMethod(className, sourceName, method.desc);
        ObjectExpression onePer = (part != null) ? part.onePer() : null;
        if (onePer == null) return null;
        // The file was only checked for the class that it names. A sub class can have another method with the same name.
        boolean exists = (onePer.argument() == 0) ? !isStatic(method) : (onePer.argument() <= Type.getArgumentCount(method.desc));
        return exists ? onePer : null;
    }

    @NotNull
    private static String toSourceName(@NotNull ClassNode type) {
        return type.name.replace('/', '.');
    }

    private static boolean isStatic(@NotNull MethodNode method) {
        return (method.access & Opcodes.ACC_STATIC) != 0;
    }

    private int createBridgeKey(@NotNull ClassNode type, @NotNull MethodNode bridge, @NotNull MethodNode original, int marker, @Nullable VanillaCalls vanillaCalls) {
        if (vanillaCalls == null) return marker;
        Set<AbstractInsnNode> remaining = Collections.newSetFromMap(new IdentityHashMap<>());
        for (MethodNode method : type.methods) {
            if (MergedMethods.hasCodeOf(method, original)) for (AbstractInsnNode instruction : method.instructions) remaining.add(instruction);
        }
        for (AbstractInsnNode instruction : bridge.instructions) {
            if (this.graphics.isDrawCall(instruction)) return HudTrace.createKey(marker, vanillaCalls.getSiteOfMovedCall(original, (MethodInsnNode)instruction, remaining));
        }
        return marker;
    }

    /**
     * @param vanillaCalls NULL if the method isn't from vanilla. Then the calls get counted in the order they have now.
     */
    private void markCalls(@NotNull MethodNode method, @Nullable VanillaCalls vanillaCalls) {
        // Calls with the same name share a number range, so it doesn't matter what other mods added before this one
        Map<String, Integer> added = new HashMap<>();
        int[] count = new int[1];
        MethodMarkers.markCalls(method, instruction -> {
            if (!this.graphics.isDrawCall(instruction)) return 0;
            if (vanillaCalls == null) return Math.min(++count[0], HudTrace.MAX_SITE);
            int site = vanillaCalls.getSite(instruction);
            return (site != 0) ? site : Math.min(FIRST_ADDED_SITE + added.merge(((MethodInsnNode)instruction).name, 1, Integer::sum), HudTrace.MAX_SITE);
        });
    }

    /**
     * @param instanceArgument see {@link MethodMarkers#mark(MethodNode, int, int)}, or {@link #NO_ARGUMENT}
     */
    private record MarkedMethod(int id, int instanceArgument) {
    }

}
