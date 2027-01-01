package de.keksuccino.persephone.hud.weave;

import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.hud.trace.TraceNode;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.VarInsnNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Writes the markers of {@link HudTrace} into a method. In Java, a marked method would look like this:
 *
 * <pre>{@code
 * TraceNode previous = HudTrace.enter(MARKER);
 * try {
 *     HudTrace.site = 1;
 *     graphics.fill(...);
 *     HudTrace.site = 0;
 * } finally {
 *     HudTrace.exit(previous);
 * }
 * }</pre>
 *
 * <p><b>This is fragile.</b> The JVM refuses to load a class if one frame is wrong, and then the mod crashes. What to know before changing something:</p>
 * <ul>
 *     <li>The new variable always comes after all existing ones, because other mods find local variables by their index.</li>
 *     <li>The writers of the mod loaders don't always calculate the frames again, so all existing frames need the new variable too. That's why the class has to be read with expanded frames.</li>
 *     <li>The handler for exceptions has to be the last one, so the ones of the method itself still come first.</li>
 *     <li>Some generated methods have no list of handlers, and the number of their variables is missing.</li>
 * </ul>
 */
final class MethodMarkers {

    private static final String TRACE = Type.getInternalName(HudTrace.class);
    private static final String NODE = Type.getInternalName(TraceNode.class);
    private static final String NODE_DESCRIPTOR = Type.getDescriptor(TraceNode.class);

    private MethodMarkers() {
    }

    /**
     * Marks the start and the end of the method.
     */
    static void mark(@NotNull MethodNode method, int marker) {
        InsnList start = new InsnList();
        start.add(pushInt(marker));
        start.add(new MethodInsnNode(Opcodes.INVOKESTATIC, TRACE, "enter", "(I)" + NODE_DESCRIPTOR, false));
        surround(method, start, "exit");
    }

    /**
     * Marks the start and the end of a method that draws another thing for every value of an argument.
     *
     * @param argument 0 for the object that has the method, 1 for the first parameter. In static methods, 0 isn't allowed.
     */
    static void mark(@NotNull MethodNode method, int marker, int argument) {
        boolean isStatic = (method.access & Opcodes.ACC_STATIC) != 0;
        Type type = (argument == 0) ? null : Type.getArgumentTypes(method.desc)[argument - 1];
        int variable = isStatic ? 0 : 1;
        for (int i = 0; i < (argument - 1); i++) variable += Type.getArgumentTypes(method.desc)[i].getSize();
        InsnList start = new InsnList();
        start.add(pushInt(marker));
        start.add(new VarInsnNode((type == null) ? Opcodes.ALOAD : type.getOpcode(Opcodes.ILOAD), (type == null) ? 0 : variable));
        if (type != null) box(start, type);
        start.add(new MethodInsnNode(Opcodes.INVOKESTATIC, TRACE, "enter", "(ILjava/lang/Object;)" + NODE_DESCRIPTOR, false));
        surround(method, start, "exit");
    }

    /**
     * Marks a method that runs vanilla code for a mod which wrapped it.
     *
     * @param key the marker of the vanilla method and the call that the mod wrapped, see {@link HudTrace#createKey(int, int)}
     */
    static void markOriginal(@NotNull MethodNode method, int key) {
        InsnList start = new InsnList();
        start.add(pushInt(key));
        start.add(new MethodInsnNode(Opcodes.INVOKESTATIC, TRACE, "enterOriginal", "(I)" + NODE_DESCRIPTOR, false));
        surround(method, start, "exitOriginal");
    }

    /**
     * Tells {@link HudTrace#site} which call runs, for all calls that can draw something.
     *
     * @param sites the number of the call, or 0 to leave it alone
     */
    static void markCalls(@NotNull MethodNode method, @NotNull ToIntFunction<AbstractInsnNode> sites) {
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            int site = sites.applyAsInt(instruction);
            if (site == 0) continue;
            InsnList before = new InsnList();
            before.add(pushInt(site));
            before.add(new FieldInsnNode(Opcodes.PUTSTATIC, TRACE, "site", "I"));
            method.instructions.insertBefore(instruction, before);
            InsnList after = new InsnList();
            after.add(new InsnNode(Opcodes.ICONST_0));
            after.add(new FieldInsnNode(Opcodes.PUTSTATIC, TRACE, "site", "I"));
            method.instructions.insert(instruction, after);
        }
    }

    private static void surround(@NotNull MethodNode method, @NotNull InsnList start, @NotNull String exitMethod) {
        int variable = findFreeVariable(method);
        method.maxLocals = variable + 1;
        method.maxStack = Math.max(method.maxStack + 1, 4);
        for (AbstractInsnNode instruction : method.instructions) if (instruction instanceof FrameNode frame) addToFrame(frame, variable);
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            int opcode = instruction.getOpcode();
            if ((opcode >= Opcodes.IRETURN) && (opcode <= Opcodes.RETURN)) method.instructions.insertBefore(instruction, createExit(variable, exitMethod));
        }
        LabelNode firstLabel = new LabelNode();
        LabelNode handlerLabel = new LabelNode();
        start.add(new VarInsnNode(Opcodes.ASTORE, variable));
        start.add(firstLabel);
        method.instructions.insert(start);
        method.instructions.add(handlerLabel);
        Object[] variables = new Object[variable + 1];
        Arrays.fill(variables, Opcodes.TOP);
        variables[variable] = NODE;
        method.instructions.add(new FrameNode(Opcodes.F_NEW, variables.length, variables, 1, new Object[]{"java/lang/Throwable"}));
        method.instructions.add(createExit(variable, exitMethod));
        method.instructions.add(new InsnNode(Opcodes.ATHROW));
        if (method.tryCatchBlocks == null) method.tryCatchBlocks = new ArrayList<>();
        method.tryCatchBlocks.add(new TryCatchBlockNode(firstLabel, handlerLabel, handlerLabel, null));
    }

    @NotNull
    private static InsnList createExit(int variable, @NotNull String exitMethod) {
        InsnList exit = new InsnList();
        exit.add(new VarInsnNode(Opcodes.ALOAD, variable));
        exit.add(new MethodInsnNode(Opcodes.INVOKESTATIC, TRACE, exitMethod, "(" + NODE_DESCRIPTOR + ")V", false));
        return exit;
    }

    private static void addToFrame(@NotNull FrameNode frame, int variable) {
        List<Object> variables = new ArrayList<>((frame.local != null) ? frame.local : List.of());
        int size = 0;
        for (Object type : variables) size += ((type == Opcodes.LONG) || (type == Opcodes.DOUBLE)) ? 2 : 1;
        for (; size < variable; size++) variables.add(Opcodes.TOP);
        variables.add(NODE);
        frame.local = variables;
    }

    private static int findFreeVariable(@NotNull MethodNode method) {
        int free = Math.max(method.maxLocals, (Type.getArgumentsAndReturnSizes(method.desc) >> 2) - (((method.access & Opcodes.ACC_STATIC) != 0) ? 1 : 0));
        for (AbstractInsnNode instruction : method.instructions) {
            // Numbers with 64 bits need two places
            if (instruction instanceof VarInsnNode variable) free = Math.max(free, variable.var + 2);
            else if (instruction instanceof IincInsnNode variable) free = Math.max(free, variable.var + 1);
        }
        return free;
    }

    private static void box(@NotNull InsnList instructions, @NotNull Type type) {
        String wrapper = switch (type.getSort()) {
            case Type.BOOLEAN -> "java/lang/Boolean";
            case Type.CHAR -> "java/lang/Character";
            case Type.BYTE -> "java/lang/Byte";
            case Type.SHORT -> "java/lang/Short";
            case Type.INT -> "java/lang/Integer";
            case Type.FLOAT -> "java/lang/Float";
            case Type.LONG -> "java/lang/Long";
            case Type.DOUBLE -> "java/lang/Double";
            default -> null;
        };
        if (wrapper != null) instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, wrapper, "valueOf", "(" + type.getDescriptor() + ")L" + wrapper + ";", false));
    }

    @NotNull
    private static AbstractInsnNode pushInt(int value) {
        if (value <= 5) return new InsnNode(Opcodes.ICONST_0 + value);
        if (value <= Byte.MAX_VALUE) return new IntInsnNode(Opcodes.BIPUSH, value);
        if (value <= Short.MAX_VALUE) return new IntInsnNode(Opcodes.SIPUSH, value);
        return new LdcInsnNode(value);
    }

}
