package de.keksuccino.persephone.hud.weave;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.FabricUtil;
import org.spongepowered.asm.util.asm.MethodNodeEx;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Knows where the methods of a class come from, after Mixin and MixinExtras changed it.
 *
 * <ul>
 *     <li>Mixin renames the methods it adds, for example to {@code handler$zzk000$mymod$onRender}. They still have an annotation with the name of their mixin.</li>
 *     <li>MixinExtras creates a method with {@code mixinextras$bridge$} in its name for every vanilla call that a mod wrapped, and moves the code of whole wrapped methods into ones that end with
 *     {@code $mixinextras$wrapped$} and a number. These have no annotation.</li>
 *     <li>The Java compiler moves the code of lambdas into own methods, and numbers them for the whole class. So their number changes when the mod adds another one anywhere in the class.</li>
 * </ul>
 */
final class MergedMethods {

    private static final String BRIDGE_PREFIX = "mixinextras$bridge$";
    private static final String WRAPPED_INFIX = "$mixinextras$wrapped$";
    private static final String MERGED_ANNOTATION = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
    private static final List<String> FORWARDING_ANNOTATIONS = List.of("Lorg/spongepowered/asm/mixin/gen/Invoker;", "Lorg/spongepowered/asm/mixin/gen/Accessor;");

    private final ClassNode type;
    /** The method that creates a lambda, by the name and descriptor of the lambda. */
    private final Map<String, MethodNode> lambdaCreators = new HashMap<>();
    private final Map<String, Integer> lambdaNumbers = new HashMap<>();

    MergedMethods(@NotNull ClassNode type) {
        this.type = type;
        for (MethodNode method : type.methods) {
            int number = 0;
            for (AbstractInsnNode instruction : method.instructions) {
                if (!(instruction instanceof InvokeDynamicInsnNode dynamic)) continue;
                for (Object argument : dynamic.bsmArgs) {
                    if (!(argument instanceof Handle handle) || !handle.getOwner().equals(type.name)) continue;
                    String key = handle.getName() + handle.getDesc();
                    if (this.lambdaCreators.putIfAbsent(key, method) == null) this.lambdaNumbers.put(key, ++number);
                }
            }
        }
    }

    /**
     * Returns the name of the class that has the method in the source code of its mod.
     *
     * @return NULL if it's the class itself.
     */
    @Nullable
    static String getMixinClass(@NotNull MethodNode method) {
        AnnotationNode annotation = getAnnotation(method, MERGED_ANNOTATION);
        if ((annotation == null) || (annotation.values == null)) return null;
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (annotation.values.get(i).equals("mixin")) return (String)annotation.values.get(i + 1);
        }
        return null;
    }

    /**
     * Returns the mod that a method of a mixin is from. Both mod loaders tell Mixin which mod a mixin config belongs to.
     */
    @NotNull
    static String getMixinMod(@NotNull MethodNode method) {
        return (method instanceof MethodNodeEx extended) ? FabricUtil.getModId(extended.getOwner().getConfig(), ModSources.UNKNOWN_MOD) : ModSources.UNKNOWN_MOD;
    }

    /**
     * True if the method only passes a call on to another one.
     */
    static boolean isForwarding(@NotNull MethodNode method) {
        for (String annotation : FORWARDING_ANNOTATIONS) if (getAnnotation(method, annotation) != null) return true;
        return false;
    }

    /**
     * True if the method runs the vanilla code that a mod wrapped.
     */
    static boolean isBridge(@NotNull MethodNode method) {
        return method.name.startsWith(BRIDGE_PREFIX);
    }

    /**
     * True if this is the moved code of a method that a mod wrapped completely. Only a {@link #isBridge(MethodNode) bridge} calls it.
     */
    static boolean isWrappedCode(@NotNull MethodNode method) {
        return method.name.contains(WRAPPED_INFIX);
    }

    /**
     * True if the method has code of the other one, either because it's the same, or because MixinExtras moved it there.
     */
    static boolean hasCodeOf(@NotNull MethodNode method, @NotNull MethodNode original) {
        return (method == original) || method.name.startsWith(original.name + WRAPPED_INFIX);
    }

    /**
     * Finds the method whose code a bridge runs a part of.
     */
    @Nullable
    MethodNode getBridgedMethod(@NotNull MethodNode bridge) {
        MethodNode user = this.lambdaCreators.get(bridge.name + bridge.desc);
        if (user == null) return null;
        int infix = user.name.indexOf(WRAPPED_INFIX);
        if (infix < 0) return user;
        // More than one mod wrapped the method, so the code that uses the bridge got moved too. The path has the method with the original name.
        String name = user.name.substring(0, infix);
        for (MethodNode method : this.type.methods) if (method.name.equals(name)) return method;
        return user;
    }

    /**
     * Returns the name that the method has in the source code, which never has a part that changes on its own.
     */
    @NotNull
    String getSourceName(@NotNull MethodNode method) {
        String key = method.name + method.desc;
        MethodNode creator = this.lambdaCreators.get(key);
        boolean lambda = method.name.contains("lambda$") && (creator != null) && (creator != method);
        if (lambda) return this.getSourceName(creator) + "#lambda" + this.lambdaNumbers.get(key);
        return (method instanceof MethodNodeEx extended) ? extended.getOriginalName() : method.name;
    }

    @Nullable
    private static AnnotationNode getAnnotation(@NotNull MethodNode method, @NotNull String descriptor) {
        if (method.visibleAnnotations == null) return null;
        for (AnnotationNode annotation : method.visibleAnnotations) if (annotation.desc.equals(descriptor)) return annotation;
        return null;
    }

}
