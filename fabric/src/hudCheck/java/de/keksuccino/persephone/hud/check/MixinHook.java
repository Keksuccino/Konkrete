package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import java.util.ArrayList;
import java.util.List;

/**
 * One place where a mixin changes the code of the game, read from the annotations of its compiled class.
 *
 * @param mixin The mixin class.
 * @param handler The method of the mixin.
 * @param type The simple name of the annotation, like {@code WrapOperation}.
 * @param targetClass The class of the game that gets changed.
 * @param method The method that gets changed, the way it is written in the annotation.
 * @param at The kind of place in there, like {@code INVOKE} or {@code HEAD}. Empty if it is for the whole method.
 * @param target The method or field at that place. Empty if there is none.
 * @param ordinal Which one of multiple equal places it is, or -1 for all of them.
 * @param constants All static fields that the handler uses, as internal class name and field name. Mixins for a part of the HUD name it like that, ours and the ones of Fabric API.
 */
record MixinHook(@NotNull String mixin, @NotNull String handler, @NotNull String type, @NotNull String targetClass, @NotNull String method, @NotNull String at, @NotNull String target, int ordinal, @NotNull List<String> constants) {

    /** Reads all hooks of a mixin class. Empty if the class is none. */
    @NotNull
    static List<MixinHook> read(@NotNull ClassNode mixin) {
        List<String> targetClasses = targetClasses(mixin);
        List<MixinHook> hooks = new ArrayList<>();
        for (MethodNode handler : mixin.methods) {
            for (AnnotationNode annotation : annotations(handler.visibleAnnotations, handler.invisibleAnnotations)) {
                for (Object method : values(annotation, "method")) {
                    List<Object> places = new ArrayList<>(values(annotation, "at"));
                    if (places.isEmpty()) places.add(new AnnotationNode(""));
                    for (Object place : places) {
                        for (String targetClass : targetClasses) {
                            hooks.add(new MixinHook(mixin.name, handler.name, simpleName(annotation), targetClass, (String) method, string((AnnotationNode) place, "value"), string((AnnotationNode) place, "target"), ordinal((AnnotationNode) place), constants(handler)));
                        }
                    }
                }
            }
        }
        return hooks;
    }

    private static List<String> targetClasses(@NotNull ClassNode mixin) {
        List<String> classes = new ArrayList<>();
        for (AnnotationNode annotation : annotations(mixin.visibleAnnotations, mixin.invisibleAnnotations)) {
            if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) continue;
            values(annotation, "value").forEach(type -> classes.add(((Type) type).getInternalName()));
            values(annotation, "targets").forEach(name -> classes.add(((String) name).replace('.', '/')));
        }
        return classes;
    }

    private static List<AnnotationNode> annotations(@Nullable List<AnnotationNode> visible, @Nullable List<AnnotationNode> invisible) {
        List<AnnotationNode> all = new ArrayList<>();
        if (visible != null) all.addAll(visible);
        if (invisible != null) all.addAll(invisible);
        return all;
    }

    private static String simpleName(@NotNull AnnotationNode annotation) {
        return annotation.desc.substring(annotation.desc.lastIndexOf('/') + 1, annotation.desc.length() - 1);
    }

    private static List<?> values(@NotNull AnnotationNode annotation, @NotNull String name) {
        if (annotation.values == null) return List.of();
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (!annotation.values.get(i).equals(name)) continue;
            Object value = annotation.values.get(i + 1);
            return value instanceof List<?> list ? list : List.of(value);
        }
        return List.of();
    }

    private static String string(@NotNull AnnotationNode annotation, @NotNull String name) {
        List<?> values = values(annotation, name);
        return values.isEmpty() ? "" : String.valueOf(values.getFirst());
    }

    private static int ordinal(@NotNull AnnotationNode annotation) {
        List<?> values = values(annotation, "ordinal");
        return values.isEmpty() ? -1 : (Integer) values.getFirst();
    }

    private static List<String> constants(@NotNull MethodNode handler) {
        List<String> names = new ArrayList<>();
        for (AbstractInsnNode insn : handler.instructions) {
            if (insn.getOpcode() == Opcodes.GETSTATIC) names.add(((FieldInsnNode) insn).owner + "." + ((FieldInsnNode) insn).name);
        }
        return names;
    }

    /** Gets the name of the changed method without its class and descriptor. */
    @NotNull
    String methodName() {
        return this.method.replaceFirst("^L[^;]+;", "").replaceFirst("\\(.*", "");
    }

    /** Gets the class and name of the method call that this hook is for, the way snapshots show it. Empty if it's for the whole method. */
    @NotNull
    String calledMethod(@NotNull GameClasses game) {
        if (!this.at.equals("INVOKE") || !this.target.startsWith("L")) return "";
        int owner = this.target.indexOf(';');
        return game.displayName(this.target.substring(1, owner)) + "." + this.target.substring(owner + 1).replaceFirst("\\(.*", "");
    }

    /** Mixins can leave out the class of a target, then it doesn't matter which one it is. */
    private boolean isTarget(@NotNull String owner, @NotNull String member) {
        return this.target.equals(member) || this.target.equals("L" + owner + ";" + member);
    }

    /**
     * Checks if the place of this hook still exists in the game.
     *
     * @return What is missing, or {@code null} if everything is there. Places with an unusual type only get checked for their method.
     */
    @Nullable
    String findProblem(@NotNull GameClasses game) {
        ClassNode node = game.get(this.targetClass);
        if (node == null) return "the class " + this.targetClass + " is gone";
        String wanted = this.method.replaceFirst("^L[^;]+;", "");
        List<MethodNode> methods = node.methods.stream().filter(candidate -> wanted.equals("*") || (wanted.contains("(") ? (candidate.name + candidate.desc).equals(wanted) : candidate.name.equals(wanted.replace("*", "")))).toList();
        if (methods.isEmpty() && !wanted.startsWith("<")) return "the method " + wanted + " is gone";
        if (methods.isEmpty()) return null;
        if (!this.at.equals("INVOKE") && !this.at.equals("FIELD") || this.target.isEmpty()) return null;
        int found = 0;
        for (MethodNode candidate : methods) {
            int count = 0;
            for (AbstractInsnNode insn : candidate.instructions) {
                if (insn instanceof MethodInsnNode call && this.isTarget(call.owner, call.name + call.desc)) count++;
                if (insn instanceof FieldInsnNode field && this.isTarget(field.owner, field.name + ":" + field.desc)) count++;
            }
            found = Math.max(found, count);
        }
        if (found > Math.max(0, this.ordinal)) return null;
        return wanted + (found == 0 ? " doesn't use " + this.target + " anymore" : " only uses " + this.target + " " + found + " times now, but the mixin wants number " + (this.ordinal + 1));
    }

}
