package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.analysis.Interpreter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Follows the values through the code of a method, so every draw call is known with its sprite, its pipeline and its position. */
final class ExprInterpreter extends Interpreter<Expr> {

    private static final String IDENTIFIER = "net/minecraft/resources/Identifier";

    private final GameClasses classes;
    private final Constants constants;
    private final List<Expr> parameters;
    private final Map<AbstractInsnNode, Expr> containers = new HashMap<>();
    private final Map<String, Integer> parameterCounts = new HashMap<>();

    /**
     * @param parameters What is known about the parameters of the method, {@code this} included. Missing ones are unknown.
     */
    ExprInterpreter(@NotNull GameClasses classes, @NotNull Constants constants, @NotNull List<Expr> parameters) {
        super(Opcodes.ASM9);
        this.classes = classes;
        this.constants = constants;
        this.parameters = parameters;
    }

    @Override
    public @Nullable Expr newValue(@Nullable Type type) {
        if (type == null) return Expr.text(1, "unset");
        if (type == Type.VOID_TYPE) return null;
        return Expr.text(type.getSize(), this.classes.displayName(type));
    }

    @Override
    public Expr newParameterValue(boolean isInstanceMethod, int local, Type type) {
        int index = 0;
        for (int slot = 0; index < this.parameters.size() && slot < local; index++) slot += this.parameters.get(index).getSize();
        if (index < this.parameters.size()) return this.parameters.get(index);
        if (isInstanceMethod && local == 0) return Expr.text(1, "this");
        // Counted per type, so a new parameter doesn't rename all others. Real names are no option, because the patched game of NeoForge has other ones.
        int number = this.parameterCounts.merge(type.getDescriptor(), 1, Integer::sum);
        return Expr.text(type.getSize(), "$" + this.classes.displayName(type) + (type.getSort() < Type.ARRAY ? number : number == 1 ? "" : number));
    }

    @Override
    public @Nullable Expr newOperation(@NotNull AbstractInsnNode insn) {
        int opcode = insn.getOpcode();
        if (opcode >= Opcodes.ICONST_M1 && opcode <= Opcodes.ICONST_5) return Expr.constant(1, opcode - Opcodes.ICONST_0);
        return switch (opcode) {
            case Opcodes.ACONST_NULL -> Expr.text(1, "null");
            case Opcodes.LCONST_0, Opcodes.LCONST_1 -> Expr.constant(2, opcode - Opcodes.LCONST_0);
            case Opcodes.FCONST_0, Opcodes.FCONST_1, Opcodes.FCONST_2 -> Expr.constant(1, opcode - Opcodes.FCONST_0);
            case Opcodes.DCONST_0, Opcodes.DCONST_1 -> Expr.constant(2, opcode - Opcodes.DCONST_0);
            case Opcodes.BIPUSH, Opcodes.SIPUSH -> Expr.constant(1, ((IntInsnNode) insn).operand);
            case Opcodes.LDC -> this.constant(((LdcInsnNode) insn).cst);
            case Opcodes.GETSTATIC -> this.constants.staticField((FieldInsnNode) insn);
            case Opcodes.NEW -> this.containers.computeIfAbsent(insn, key -> Expr.container("new " + this.classes.displayName(((TypeInsnNode) insn).desc)));
            default -> Expr.text(1, "?");
        };
    }

    private Expr constant(Object value) {
        return switch (value) {
            case Integer number -> Expr.constant(1, number);
            case Float number -> Expr.constant(1, number);
            case Long number -> Expr.constant(2, number);
            case Double number -> Expr.constant(2, number);
            case String string -> Expr.string(string);
            case Type type -> Expr.text(1, this.classes.displayName(type) + ".class");
            case ConstantDynamic dynamic -> Expr.text(dynamic.getSize(), dynamic.getName());
            default -> Expr.text(1, "?");
        };
    }

    @Override
    public Expr copyOperation(AbstractInsnNode insn, Expr value) {
        return value;
    }

    @Override
    public @Nullable Expr unaryOperation(AbstractInsnNode insn, Expr value) {
        return switch (insn.getOpcode()) {
            case Opcodes.INEG, Opcodes.FNEG, Opcodes.LNEG, Opcodes.DNEG -> Expr.constant(value.getSize(), 0).plus(value, -1);
            case Opcodes.IINC -> value.plus(Expr.constant(1, ((IincInsnNode) insn).incr), 1);
            case Opcodes.I2L, Opcodes.F2L, Opcodes.D2L, Opcodes.I2D, Opcodes.L2D, Opcodes.F2D -> value.withSize(2);
            case Opcodes.L2I, Opcodes.D2I, Opcodes.L2F, Opcodes.D2F -> value.withSize(1);
            case Opcodes.I2F, Opcodes.F2I, Opcodes.I2B, Opcodes.I2C, Opcodes.I2S, Opcodes.CHECKCAST -> value;
            case Opcodes.GETFIELD -> {
                FieldInsnNode field = (FieldInsnNode) insn;
                Set<String> textures = this.constants.texturesOf(field.owner, field.desc);
                yield Expr.text(Type.getType(field.desc).getSize(), (textures.isEmpty() ? "" : this.classes.displayName(field.owner)) + "." + field.name, textures);
            }
            case Opcodes.NEWARRAY, Opcodes.ANEWARRAY -> this.containers.computeIfAbsent(insn, key -> Expr.container("new[]"));
            case Opcodes.ARRAYLENGTH -> Expr.text(1, value + ".length");
            case Opcodes.INSTANCEOF -> Expr.text(1, "instanceof");
            default -> null;
        };
    }

    @Override
    public @Nullable Expr binaryOperation(AbstractInsnNode insn, Expr first, Expr second) {
        return switch (insn.getOpcode()) {
            case Opcodes.IADD, Opcodes.LADD, Opcodes.FADD, Opcodes.DADD -> first.plus(second, 1);
            case Opcodes.ISUB, Opcodes.LSUB, Opcodes.FSUB, Opcodes.DSUB -> first.plus(second, -1);
            case Opcodes.IMUL, Opcodes.LMUL, Opcodes.FMUL, Opcodes.DMUL -> first.times(second);
            case Opcodes.IDIV, Opcodes.LDIV -> first.wholeDivision(second);
            case Opcodes.FDIV, Opcodes.DDIV -> first.operation("/", second);
            case Opcodes.IREM, Opcodes.LREM, Opcodes.FREM, Opcodes.DREM -> first.operation("%", second);
            case Opcodes.ISHL, Opcodes.LSHL -> first.operation("<<", second);
            case Opcodes.ISHR, Opcodes.LSHR, Opcodes.IUSHR, Opcodes.LUSHR -> first.operation(">>", second);
            case Opcodes.IAND, Opcodes.LAND -> first.operation("&", second);
            case Opcodes.IOR, Opcodes.LOR -> first.operation("|", second);
            case Opcodes.IXOR, Opcodes.LXOR -> first.operation("^", second);
            case Opcodes.LALOAD, Opcodes.DALOAD -> Expr.text(2, first + "[]");
            case Opcodes.IALOAD, Opcodes.FALOAD, Opcodes.AALOAD, Opcodes.BALOAD, Opcodes.CALOAD, Opcodes.SALOAD -> Expr.text(1, first + "[]", first.textures());
            case Opcodes.LCMP, Opcodes.FCMPL, Opcodes.FCMPG, Opcodes.DCMPL, Opcodes.DCMPG -> Expr.text(1, "?");
            case Opcodes.PUTFIELD -> {
                first.add(second.textures());
                yield null;
            }
            default -> null;
        };
    }

    @Override
    public @Nullable Expr ternaryOperation(AbstractInsnNode insn, Expr array, Expr index, Expr value) {
        array.add(value.textures());
        return null;
    }

    @Override
    public @Nullable Expr naryOperation(AbstractInsnNode insn, List<? extends Expr> values) {
        if (insn instanceof InvokeDynamicInsnNode dynamic) return this.dynamicCall(dynamic, values);
        if (!(insn instanceof MethodInsnNode call)) return Expr.container("new[]");
        Type returnType = Type.getReturnType(call.desc);
        if (call.name.equals("<init>")) {
            Set<String> textures = textures(values);
            values.getFirst().add(textures);
            return null;
        }
        if (returnType == Type.VOID_TYPE) return null;
        if (call.owner.equals(IDENTIFIER) && returnType.getSort() == Type.OBJECT && returnType.getInternalName().equals(IDENTIFIER)) return this.identifier(call, values);
        if (returnType.getSort() < Type.ARRAY) return Expr.text(returnType.getSize(), this.callText(call, values));
        Set<String> textures = Expr.union(textures(values), this.constants.texturesReturnedBy(call));
        if (returnType.getSort() == Type.OBJECT && returnType.getInternalName().equals("java/lang/String") && textures.isEmpty()) return Expr.text(1, this.callText(call, values));
        return Expr.text(1, textures.isEmpty() ? this.callText(call, values) : this.classes.displayName(call.owner) + "." + call.name + "()", textures);
    }

    private static Set<String> textures(@NotNull List<? extends Expr> values) {
        Set<String> textures = Set.of();
        for (Expr value : values) textures = Expr.union(textures, value.textures());
        return textures;
    }

    private String callText(@NotNull MethodInsnNode call, @NotNull List<? extends Expr> values) {
        if (call.name.equals("guiWidth")) return "w";
        if (call.name.equals("guiHeight")) return "h";
        String strings = values.stream().filter(value -> value.string() != null).map(Expr::toString).collect(Collectors.joining(", "));
        return call.name + "(" + strings + ")";
    }

    private Expr identifier(@NotNull MethodInsnNode call, @NotNull List<? extends Expr> values) {
        Expr last = values.getLast();
        String path = last.string();
        return switch (call.name) {
            case "withDefaultNamespace", "parse" -> path == null ? Expr.text(1, "Identifier") : Expr.texture(path);
            case "fromNamespaceAndPath" -> {
                String namespace = values.getFirst().string();
                if (path == null) yield Expr.text(1, "Identifier");
                yield Expr.texture(namespace == null || namespace.equals("minecraft") ? path : namespace + ":" + path);
            }
            case "withPrefix" -> path == null ? Expr.text(1, "Identifier") : Expr.texture(path + "*");
            case "withSuffix" -> path == null ? Expr.text(1, "Identifier") : Expr.texture("*" + path);
            default -> Expr.text(1, call.name + "()", new TreeSet<>(textures(values)));
        };
    }

    private Expr dynamicCall(@NotNull InvokeDynamicInsnNode insn, @NotNull List<? extends Expr> values) {
        Lambda lambda = Lambda.of(insn);
        if (lambda != null) return Expr.lambda(lambda);
        if (insn.name.equals("makeConcatWithConstants")) {
            // The recipe has the character 1 in place of every joined value.
            StringBuilder text = new StringBuilder();
            int next = 0;
            for (char character : ((String) insn.bsmArgs[0]).toCharArray()) {
                if (character != '\1') {
                    text.append(character);
                    continue;
                }
                String known = values.get(next++).string();
                text.append(known == null ? "*" : known);
            }
            return Expr.string(text.toString());
        }
        return Expr.text(Type.getReturnType(insn.desc).getSize(), insn.name + "()");
    }

    @Override
    public void returnOperation(AbstractInsnNode insn, Expr value, Expr expected) {
    }

    @Override
    public Expr merge(Expr first, Expr second) {
        return first.merge(second);
    }

}
