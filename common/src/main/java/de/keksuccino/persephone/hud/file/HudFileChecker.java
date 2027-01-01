package de.keksuccino.persephone.hud.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Checks if everything that a HUD file mentions really exists in the mod. So a renamed method shows up in the log of the developer right away, and not as a strange bug in a game with many mods.
 */
final class HudFileChecker {

    private static final String LISTENER_DESCRIPTOR = "(Ljava/lang/String;Ljava/util/Map;)V";

    private final ModClasses classes;
    private final HudFileProblems problems;

    HudFileChecker(@NotNull ModClasses classes, @NotNull HudFileProblems problems) {
        this.classes = classes;
        this.problems = problems;
    }

    /**
     * @return The same file with the real names of all classes, and without everything that can't work.
     */
    @NotNull
    HudFile check(@NotNull HudFile file) {
        List<HudFilePart> parts = new ArrayList<>();
        Map<MethodReference, String> owners = new HashMap<>();
        for (HudFilePart part : file.parts()) {
            String path = "parts." + part.key();
            List<MethodReference> methods = new ArrayList<>();
            for (MethodReference method : this.checkMethods(path + ".drawn_by", part.methods())) {
                String owner = owners.putIfAbsent(method, part.key());
                if (owner == null) methods.add(method);
                else this.problems.add(path + ".drawn_by", "The part '" + owner + "' already has the same method. Only the first one gets it. If one method draws both, move the code of each into its own method.");
            }
            if (methods.isEmpty() && part.layers().isEmpty()) continue;
            if ((part.onePer() != null) && !this.checkExpression(path + ".one_per", part.onePer(), methods)) continue;
            if (part.nameSource() != null) this.checkExpression(path + ".name", part.nameSource(), methods);
            parts.add(part.withMethods(methods));
        }
        return new HudFile(file.modId(), file.location(), List.copyOf(parts), (file.listener() != null) ? this.checkListener(file.listener()) : null);
    }

    /**
     * One of them is enough, because the others can be for another mod loader.
     */
    @NotNull
    private List<MethodReference> checkMethods(@NotNull String path, @NotNull List<MethodReference> methods) {
        List<MethodReference> existing = new ArrayList<>();
        List<String> reasons = new ArrayList<>();
        for (MethodReference method : methods) {
            String className = this.classes.findRealName(method.className());
            MethodReference realMethod = (className != null) ? method.withClassName(className) : method;
            if ((className != null) && !this.findMethods(realMethod).isEmpty()) existing.add(realMethod);
            else reasons.add((className == null) ? "The mod has no class '" + method.className() + "'." : this.describeMissingMethod(realMethod));
        }
        if (existing.isEmpty()) for (String reason : reasons) this.problems.add(path, reason);
        return existing;
    }

    @NotNull
    private List<MethodNode> findMethods(@NotNull MethodReference reference) {
        ClassNode type = this.classes.get(reference.className());
        return (type == null) ? List.of() : type.methods.stream().filter(method -> ((method.access & Opcodes.ACC_BRIDGE) == 0) && reference.matches(method.name, method.desc)).toList();
    }

    @NotNull
    private String describeMissingMethod(@NotNull MethodReference method) {
        ClassNode type = this.classes.get(method.className());
        String start = "The class " + method.className() + " has no method '" + method.method() + "'";
        if (method.parameters() != null) {
            List<String> others = type.methods.stream().filter(other -> other.name.equals(method.method())).map(HudFileChecker::describe).toList();
            if (!others.isEmpty()) return start + " with these parameters. These exist: " + String.join(", ", others) + ".";
        }
        for (String parent = type.superName; parent != null; ) {
            ClassNode parentType = this.classes.get(parent.replace('/', '.'));
            if (parentType == null) break;
            if (parentType.methods.stream().anyMatch(other -> other.name.equals(method.method()))) {
                String parentName = parentType.name.replace('/', '.');
                return start + ", because it comes from " + parentName + ". Use " + parentName + "#" + method.method() + ", and \"one_per\" if it draws other things too.";
            }
            parent = parentType.superName;
        }
        TreeSet<String> names = new TreeSet<>();
        for (MethodNode other : type.methods) if (!other.name.startsWith("<") && ((other.access & Opcodes.ACC_SYNTHETIC) == 0)) names.add(other.name);
        return start + "." + Spelling.suggest(method.method(), names);
    }

    @NotNull
    private static String describe(@NotNull MethodNode method) {
        return method.name + "(" + MethodReference.describeParameters(method.desc, false).replace(",", ", ") + ")";
    }

    @Nullable
    private MethodReference checkListener(@NotNull MethodReference listener) {
        List<MethodReference> existing = this.checkMethods("listener", List.of(listener));
        if (existing.isEmpty()) return null;
        for (MethodNode method : this.findMethods(existing.getFirst())) if (isStatic(method) && method.desc.equals(LISTENER_DESCRIPTOR)) return existing.getFirst();
        this.problems.add("listener", "'" + listener.method() + "' has to be static and have the parameters (String part, Map<String, Object> state).");
        return null;
    }

    private static boolean isStatic(@NotNull MethodNode method) {
        return (method.access & Opcodes.ACC_STATIC) != 0;
    }

    // ---------------------------------------- Expressions ----------------------------------------

    private boolean checkExpression(@NotNull String path, @NotNull ObjectExpression expression, @NotNull List<MethodReference> methods) {
        for (MethodReference reference : methods) {
            for (MethodNode method : this.findMethods(reference)) {
                String problem = this.findProblem(expression, reference.className(), method);
                if (problem == null) continue;
                this.problems.add(path, problem);
                return false;
            }
        }
        return true;
    }

    @Nullable
    private String findProblem(@NotNull ObjectExpression expression, @NotNull String className, @NotNull MethodNode method) {
        String type = className;
        if (expression.argument() == 0) {
            if (isStatic(method)) return "'" + describe(method) + "' is static, so there is no \"this\". Use one of its parameters instead, like arg1.";
        } else {
            Type[] parameters = Type.getArgumentTypes(method.desc);
            if (expression.argument() > parameters.length) return "'" + describe(method) + "' has only " + parameters.length + " parameters, so there is no arg" + expression.argument() + ".";
            type = parameters[expression.argument() - 1].getClassName();
        }
        for (String step : expression.steps()) {
            Members members = new Members();
            this.collectMembers(type, members);
            String next = members.types.get(step);
            // Nobody knows what classes of Minecraft and Java have, because this can't read them
            if ((next == null) && !members.complete) return null;
            if (next == null) return "The class " + type + " has no " + (ObjectExpression.isMethod(step) ? "method" : "field") + " '" + step + "'." + Spelling.suggest(step, members.types.keySet());
            type = next;
        }
        return null;
    }

    private void collectMembers(@NotNull String className, @NotNull Members members) {
        if (className.equals("java.lang.Object")) return;
        ClassNode type = this.classes.get(className);
        if (type == null) {
            members.complete = false;
            return;
        }
        for (FieldNode field : type.fields) members.types.putIfAbsent(field.name, Type.getType(field.desc).getClassName());
        for (MethodNode method : type.methods) {
            Type result = Type.getReturnType(method.desc);
            if (method.desc.startsWith("()") && !method.name.startsWith("<") && (result != Type.VOID_TYPE)) members.types.putIfAbsent(ObjectExpression.toMethod(method.name), result.getClassName());
        }
        for (String parent : this.classes.getParents(type)) this.collectMembers(parent, members);
    }

    /**
     * Everything that an expression can use of an object.
     */
    private static final class Members {

        /** The class of every field, and the class that every method returns. */
        private final Map<String, String> types = new HashMap<>();
        private boolean complete = true;

    }

}
