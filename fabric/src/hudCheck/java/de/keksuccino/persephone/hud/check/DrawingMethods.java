package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Knows every method of the game that draws something, directly or through other methods.<br>
 * It starts at the few methods that add something to the picture of a frame, and goes up through their callers from there.
 * So new draw methods and new helper classes never have to get added to a list.
 */
final class DrawingMethods {

    private final GameClasses classes;
    private final GuiNames names;
    private final Map<String, List<Call>> callsByMethod = new HashMap<>();
    private final Map<MethodId, List<Creation>> lambdasByBody = new HashMap<>();
    private final Map<String, List<Creation>> lambdasByInterfaceMethod = new HashMap<>();
    /** Lambdas that the code keeps in a field to run them later, by the name of the field. */
    private final Map<String, List<Creation>> lambdasByField = new HashMap<>();
    private final Map<String, List<MethodId>> readersByField = new HashMap<>();
    private final Map<String, List<MethodId>> creatorsByAnonymousClass = new HashMap<>();
    private final Set<MethodId> graphicsCreators = new LinkedHashSet<>();
    private final Set<MethodId> drawing = new HashSet<>();

    private record Call(@NotNull MethodId caller, @NotNull String owner, boolean virtual) {}

    private record Creation(@NotNull MethodId creator, @NotNull Lambda lambda) {}

    DrawingMethods(@NotNull GameClasses classes, @NotNull GuiNames names) {
        this.classes = classes;
        this.names = names;
        Deque<MethodId> open = new ArrayDeque<>();
        for (ClassNode node : classes.all()) {
            for (MethodNode method : node.methods) this.index(new MethodId(node.name, method.name, method.desc), method, open);
        }
        while (!open.isEmpty()) this.visitCallers(open.pop(), open);
    }

    private void index(@NotNull MethodId id, @NotNull MethodNode method, @NotNull Deque<MethodId> open) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call) {
                if (this.names.isSink(call.owner, call.desc) || this.names.isStratum(call.owner, call.name)) this.mark(id, open);
                if (call.name.equals("<init>") && call.owner.equals(this.names.graphics()) && !id.owner().equals(this.names.graphics())) this.graphicsCreators.add(id);
                if (call.name.equals("<init>") && GameClasses.isAnonymous(call.owner)) this.creatorsByAnonymousClass.computeIfAbsent(call.owner, key -> new ArrayList<>()).add(id);
                boolean virtual = call.getOpcode() == Opcodes.INVOKEVIRTUAL || call.getOpcode() == Opcodes.INVOKEINTERFACE;
                this.callsByMethod.computeIfAbsent(call.name + call.desc, key -> new ArrayList<>()).add(new Call(id, call.owner, virtual));
            } else if (insn instanceof FieldInsnNode field && (insn.getOpcode() == Opcodes.GETFIELD || insn.getOpcode() == Opcodes.GETSTATIC) && field.desc.startsWith("Ljava/")) {
                this.readersByField.computeIfAbsent(fieldKey(field), key -> new ArrayList<>()).add(id);
            } else if (insn instanceof InvokeDynamicInsnNode dynamic) {
                Lambda lambda = Lambda.of(dynamic);
                if (lambda == null) continue;
                if (this.names.isStratum(lambda.body().owner(), lambda.body().name())) this.mark(id, open);
                Creation creation = new Creation(id, lambda);
                this.lambdasByBody.computeIfAbsent(lambda.body(), key -> new ArrayList<>()).add(creation);
                if (insn.getNext() instanceof FieldInsnNode field) this.lambdasByField.computeIfAbsent(fieldKey(field), key -> new ArrayList<>()).add(creation);
                this.lambdasByInterfaceMethod.computeIfAbsent(lambda.interfaceMethod() + lambda.interfaceDescriptor(), key -> new ArrayList<>()).add(creation);
            }
        }
    }

    private void visitCallers(@NotNull MethodId method, @NotNull Deque<MethodId> open) {
        this.creatorsByAnonymousClass.getOrDefault(method.owner(), List.of()).forEach(creator -> this.mark(creator, open));
        for (Call call : this.callsByMethod.getOrDefault(method.name() + method.descriptor(), List.of())) {
            if (this.canReach(call.owner(), call.virtual(), method)) this.mark(call.caller(), open);
        }
        for (Creation creation : this.lambdasByBody.getOrDefault(method, List.of())) {
            Lambda lambda = creation.lambda();
            if (this.classes.get(lambda.type()) == null) {
                // Nobody knows who calls a Runnable or Consumer, so the method that creates it counts as its caller.
                this.mark(creation.creator(), open);
                this.lambdasByField.forEach((field, creations) -> {
                    if (creations.contains(creation)) this.readersByField.getOrDefault(field, List.of()).forEach(reader -> this.mark(reader, open));
                });
            } else {
                for (Call call : this.callsByMethod.getOrDefault(lambda.interfaceMethod() + lambda.interfaceDescriptor(), List.of())) {
                    if (this.classes.isSubclass(lambda.type(), call.owner())) this.mark(call.caller(), open);
                }
            }
        }
    }

    private boolean canReach(@NotNull String owner, boolean virtual, @NotNull MethodId method) {
        if (owner.equals(method.owner())) return true;
        // An anonymous class belongs to the code that creates it, the same as a lambda. Otherwise, everything that uses its interface would count as drawing.
        if (GameClasses.isAnonymous(method.owner())) return false;
        if (virtual && this.classes.get(owner) != null && this.classes.isSubclass(method.owner(), owner)) return true;
        return this.classes.isSubclass(owner, method.owner()) && method.equals(this.classes.resolve(owner, method.name(), method.descriptor()));
    }

    private void mark(@NotNull MethodId method, @NotNull Deque<MethodId> open) {
        if (this.names.canDraw(method.owner()) && this.drawing.add(method)) open.push(method);
    }

    boolean draws(@NotNull MethodId method) {
        return this.drawing.contains(method);
    }

    /** Gets everything that a call can run and that draws something. Empty if the call has nothing to do with drawing. */
    @NotNull
    List<MethodId> drawingTargets(@NotNull MethodInsnNode call) {
        if (this.classes.get(call.owner) == null) return List.of();
        boolean virtual = call.getOpcode() == Opcodes.INVOKEVIRTUAL || call.getOpcode() == Opcodes.INVOKEINTERFACE;
        return this.classes.targets(call.owner, call.name, call.desc, virtual).stream()
                .filter(this::draws).filter(target -> !GameClasses.isAnonymous(target.owner()) || target.owner().equals(call.owner)).toList();
    }

    /** Gets all methods of an anonymous class that draw something. */
    @NotNull
    List<MethodId> drawingMethodsOf(@NotNull String anonymousClass) {
        ClassNode node = this.classes.get(anonymousClass);
        if (node == null) return List.of();
        return node.methods.stream().map(method -> new MethodId(anonymousClass, method.name, method.desc)).filter(this::draws).filter(method -> !this.classes.isLambdaBody(method)).toList();
    }

    /** Gets the methods that create a lambda which runs when the given interface method gets called, and which draws something. */
    @NotNull
    List<MethodId> drawingLambdaCreators(@NotNull MethodInsnNode call) {
        if (call.getOpcode() != Opcodes.INVOKEINTERFACE) return List.of();
        return this.lambdasByInterfaceMethod.getOrDefault(call.name + call.desc, List.of()).stream()
                .filter(creation -> this.classes.get(creation.lambda().type()) != null && this.classes.isSubclass(creation.lambda().type(), call.owner))
                .filter(creation -> this.draws(creation.lambda()))
                .map(creation -> this.home(creation.creator()))
                .distinct().toList();
    }

    /** Gets the methods that put a drawing lambda into a field, for the code that runs it from there. */
    @NotNull
    List<MethodId> drawingLambdaCreators(@NotNull FieldInsnNode field) {
        return this.lambdasByField.getOrDefault(fieldKey(field), List.of()).stream().filter(creation -> this.draws(creation.lambda())).map(creation -> this.home(creation.creator())).distinct().toList();
    }

    @NotNull
    private static String fieldKey(@NotNull FieldInsnNode field) {
        return field.owner + "." + field.name;
    }

    boolean draws(@NotNull Lambda lambda) {
        if (this.draws(lambda.body()) || this.names.isStratum(lambda.body().owner(), lambda.body().name())) return true;
        return lambda.virtual() && this.classes.targets(lambda.body().owner(), lambda.body().name(), lambda.body().descriptor(), true).stream().anyMatch(this::draws);
    }

    /** Gets the real method around the body of a lambda, or the method itself if it is none. */
    @NotNull
    MethodId home(@NotNull MethodId method) {
        MethodId home = method;
        while (this.classes.isLambdaBody(home)) {
            List<Creation> creations = this.lambdasByBody.get(home);
            if (creations == null) return home;
            home = creations.getFirst().creator();
        }
        return home;
    }

    /** Gets every method that starts a new picture by creating the object that everything gets drawn with. */
    @NotNull
    Set<MethodId> graphicsCreators() {
        return this.graphicsCreators;
    }

}
